import {
  acceptedSchema,
  apiErrorSchema,
  exportPageSchema,
  heldSessionSchema,
  hiddenDevicesSchema,
  sessionSchema,
} from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";
import { z } from "zod";

import {
  API,
  testBundle,
  testClient,
  typedSubmission,
  versus,
  type Device,
} from "../test/fixtures.js";

import { createApp } from "./app.js";
import { pseudonymFor } from "./crypto.js";

const now = new Date("2026-12-10T12:00:00Z");
const app = createApp(testBundle, () => now);
const { newDevice, submit } = testClient(app, () => now);

function get(path: string, token: string): Promise<Response> {
  return app.fetch(
    new Request(`${API}${path}`, { headers: { Authorization: `Bearer ${token}` } }),
    env,
  );
}

function post(path: string, token: string): Promise<Response> {
  return app.fetch(
    new Request(`${API}${path}`, { method: "POST", headers: { Authorization: `Bearer ${token}` } }),
    env,
  );
}

async function statusOf(id: string): Promise<string | undefined> {
  const row = await env.DB.prepare("SELECT status FROM sessions WHERE id = ?")
    .bind(id)
    .first<{ status: string }>();
  return row?.status;
}

async function pairRows(id: string): Promise<number> {
  const row = await env.DB.prepare("SELECT COUNT(*) AS count FROM pair_ratios WHERE session_id = ?")
    .bind(id)
    .first<{ count: number }>();
  return row?.count ?? -1;
}

/** Three devices at +20%, then a fourth at +300%, which is held. */
async function heldSession(): Promise<{ id: string; device: Device }> {
  const release = crypto.randomUUID();
  for (let index = 0; index < 3; index += 1) {
    await submit(await newDevice(), versus(50, 60, release));
  }
  const device = await newDevice();
  const session = versus(15, 60, release);
  const response = await submit(device, session);
  expect(acceptedSchema.parse(await response.json()).status).toBe("held");
  return { id: session.id, device };
}

describe("export", () => {
  test("pages through every session in id order, 20 at a time, each as a stored session", async () => {
    const ids: string[] = [];
    for (let deviceIndex = 0; deviceIndex < 3; deviceIndex += 1) {
      const device = await newDevice();
      for (let index = 0; index < 15; index += 1) {
        const session = typedSubmission();
        expect((await submit(device, session)).status).toBe(201);
        ids.push(session.id);
      }
    }
    const sizes: number[] = [];
    const seen: string[] = [];
    let after = "";
    for (;;) {
      const response = await get(`/v1/export/sessions?after=${after}`, env.EXPORT_TOKEN);
      expect(response.status).toBe(200);
      const page = exportPageSchema.parse(await response.json());
      sizes.push(page.sessions.length);
      seen.push(...page.sessions.map((session) => session.id));
      if (page.next === null) {
        break;
      }
      after = page.next;
    }
    const total = await env.DB.prepare("SELECT COUNT(*) AS count FROM sessions").first<{
      count: number;
    }>();
    const count = total?.count ?? 0;
    expect(count).toBeGreaterThanOrEqual(45);
    const expectedSizes = Array.from({ length: Math.ceil(count / 20) }, (_unused, index) =>
      Math.min(20, count - index * 20),
    );
    expect(sizes).toEqual(expectedSizes);
    expect(seen).toEqual([...seen].sort());
    expect(seen).toEqual(expect.arrayContaining(ids));
  });

  test("passes the stored text through with submittedAt and status added", async () => {
    const device = await newDevice();
    const session = typedSubmission();
    await submit(device, session);
    // Start the page just before this session, whatever else the file has stored.
    const previous = await env.DB.prepare("SELECT MAX(id) AS id FROM sessions WHERE id < ?")
      .bind(session.id)
      .first<{ id: string | null }>();
    const after = previous?.id ?? "";
    const response = await get(`/v1/export/sessions?after=${after}`, env.EXPORT_TOKEN);
    const text = await response.text();
    const [exported] = z
      .object({ sessions: z.array(sessionSchema) })
      .parse(JSON.parse(text)).sessions;
    expect(exported).toMatchObject({
      id: session.id,
      deviceKey: device.deviceKey,
      submittedAt: now.toISOString(),
      status: "accepted",
      runs: session.runs,
    });
  });

  test("lists hidden devices by key", async () => {
    const device = await newDevice();
    await env.DB.prepare("UPDATE devices SET hidden = 1 WHERE device_key = ?")
      .bind(device.deviceKey)
      .run();
    const response = await get("/v1/export/hidden-devices", env.EXPORT_TOKEN);
    expect(hiddenDevicesSchema.parse(await response.json()).hiddenDevices).toContain(
      device.deviceKey,
    );
  });
});

describe("moderation", () => {
  test("lists held sessions with each pair next to its median", async () => {
    const { id, device } = await heldSession();
    const response = await get("/v1/admin/held", env.ADMIN_TOKEN);
    expect(response.status).toBe(200);
    const held = z.array(heldSessionSchema).parse(await response.json());
    const entry = held.find((session) => session.id === id);
    expect(entry?.device).toBe(await pseudonymFor(device.deviceKey));
    expect(entry?.pairs[0]?.logRatio).toBeCloseTo(Math.log(4), 6);
    expect(entry?.pairs[0]?.medianLogRatio).toBeCloseTo(Math.log(1.2), 6);
  });

  test("approving a held session adds its ratios to the medians", async () => {
    const { id } = await heldSession();
    const response = await post(`/v1/admin/sessions/${id}/approve`, env.ADMIN_TOKEN);
    expect(acceptedSchema.parse(await response.json())).toEqual({ id, status: "accepted" });
    expect(await statusOf(id)).toBe("accepted");
    expect(await pairRows(id)).toBe(1);
  });

  test("hiding a session removes its ratios, and approving it shows it again", async () => {
    const session = typedSubmission();
    await submit(await newDevice(), session);
    expect(await pairRows(session.id)).toBe(1);
    const hidden = await post(`/v1/admin/sessions/${session.id}/hide`, env.ADMIN_TOKEN);
    expect(acceptedSchema.parse(await hidden.json()).status).toBe("hidden");
    expect(await pairRows(session.id)).toBe(0);
    await post(`/v1/admin/sessions/${session.id}/approve`, env.ADMIN_TOKEN);
    expect(await statusOf(session.id)).toBe("accepted");
    expect(await pairRows(session.id)).toBe(1);
  });

  test("hides and shows a device by its pseudonym", async () => {
    const device = await newDevice();
    const pseudonym = await pseudonymFor(device.deviceKey);
    const hide = await post(`/v1/admin/devices/${pseudonym}/hide`, env.ADMIN_TOKEN);
    expect(await hide.json()).toEqual({ device: pseudonym, hidden: true });
    const listed = async () =>
      hiddenDevicesSchema.parse(
        await (await get("/v1/export/hidden-devices", env.EXPORT_TOKEN)).json(),
      ).hiddenDevices;
    expect(await listed()).toContain(device.deviceKey);
    const show = await post(`/v1/admin/devices/${pseudonym}/show`, env.ADMIN_TOKEN);
    expect(await show.json()).toEqual({ device: pseudonym, hidden: false });
    expect(await listed()).not.toContain(device.deviceKey);
  });

  test("answers 404 for an unknown session or device", async () => {
    for (const path of [
      `/v1/admin/sessions/${crypto.randomUUID()}/approve`,
      `/v1/admin/sessions/${crypto.randomUUID()}/hide`,
      "/v1/admin/devices/0123456789abcdef/hide",
    ]) {
      const response = await post(path, env.ADMIN_TOKEN);
      expect(response.status).toBe(404);
      expect(apiErrorSchema.parse(await response.json()).error).toBe("not_found");
    }
  });
});

describe("tokens", () => {
  test("each token opens only its own endpoints", async () => {
    const cases: [string, Promise<Response>][] = [
      ["no token", app.fetch(new Request(`${API}/v1/export/sessions`), env)],
      ["a wrong token", get("/v1/export/sessions", "wrong")],
      ["the admin token on export", get("/v1/export/hidden-devices", env.ADMIN_TOKEN)],
      ["the export token on moderation", get("/v1/admin/held", env.EXPORT_TOKEN)],
      [
        "the export token approving",
        post(`/v1/admin/sessions/${crypto.randomUUID()}/approve`, env.EXPORT_TOKEN),
      ],
    ];
    for (const [name, pending] of cases) {
      const response = await pending;
      expect({ name, status: response.status }).toEqual({ name, status: 401 });
      expect(apiErrorSchema.parse(await response.json()).error).toBe("unauthorized");
    }
  });
});
