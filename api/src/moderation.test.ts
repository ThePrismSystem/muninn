import {
  apiErrorSchema,
  exportPageSchema,
  heldSessionSchema,
  hiddenDevicesSchema,
  receivedSchema,
  sessionSchema,
  toRecord,
  type Session,
} from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";
import { z } from "zod";

import { API, VITA_NEXT, storeSession, testClient, typedSubmission } from "../test/fixtures.js";

import { createApp } from "./app.js";
import { pseudonymFor } from "./crypto.js";

const now = new Date("2026-12-10T12:00:00Z");
const app = createApp(() => now);
const { newDevice } = testClient(app, () => now);
const PAGE_SIZE = 200;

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

/** Every session the export sends, page by page, with each page's size. */
async function exportAll(): Promise<{ sessions: Session[]; sizes: number[] }> {
  const sessions: Session[] = [];
  const sizes: number[] = [];
  let after: string | null = "";
  while (after !== null) {
    const response = await get(`/v1/export/sessions?after=${after}`, env.EXPORT_TOKEN);
    expect(response.status).toBe(200);
    const page = exportPageSchema.parse(await response.json());
    sizes.push(page.sessions.length);
    sessions.push(...page.sessions);
    after = page.next;
  }
  return { sessions, sizes };
}

describe("export", () => {
  test("pages through checked sessions in id order, 200 at a time", async () => {
    const device = await newDevice();
    const ids: string[] = [];
    for (let index = 0; index < PAGE_SIZE + 50; index += 1) {
      ids.push((await storeSession({ device, status: "accepted", submittedAt: now })).id);
    }
    const { sessions, sizes } = await exportAll();
    const seen = sessions.map((session) => session.id);
    expect(seen).toEqual([...seen].sort());
    expect(seen).toEqual(expect.arrayContaining(ids));
    expect(sizes.slice(0, -1).every((size) => size === PAGE_SIZE)).toBe(true);
    expect(sizes.at(-1)).toBe(seen.length - PAGE_SIZE * (sizes.length - 1));
  });

  test("adds submittedAt and status to each stored record", async () => {
    const device = await newDevice();
    const record = await storeSession({ device, status: "held", submittedAt: now });
    const previous = await env.DB.prepare("SELECT MAX(id) AS id FROM sessions WHERE id < ?")
      .bind(record.id)
      .first<{ id: string | null }>();
    const response = await get(`/v1/export/sessions?after=${previous?.id ?? ""}`, env.EXPORT_TOKEN);
    const [exported] = z
      .object({ sessions: z.array(sessionSchema) })
      .parse(JSON.parse(await response.text())).sessions;
    expect(exported).toEqual({ ...record, submittedAt: now.toISOString(), status: "held" });
  });

  test.each(["{}", "[]", " "])(
    "answers 500 rather than splicing a stored record of %j",
    async (stored) => {
      const device = await newDevice();
      const id = crypto.randomUUID();
      await env.DB.prepare(
        `INSERT INTO sessions (id, device_key, submitted_at, status, raw_bytes, record)
         VALUES (?, ?, ?, 'accepted', 1, ?)`,
      )
        .bind(id, device.deviceKey, now.toISOString(), stored)
        .run();
      const previous = await env.DB.prepare("SELECT MAX(id) AS id FROM sessions WHERE id < ?")
        .bind(id)
        .first<{ id: string | null }>();
      try {
        const page = `/v1/export/sessions?after=${previous?.id ?? ""}`;
        expect((await get(page, env.EXPORT_TOKEN)).status).toBe(500);
      } finally {
        await env.DB.prepare("DELETE FROM sessions WHERE id = ?").bind(id).run();
      }
    },
  );

  test("leaves out pending, refused and hidden sessions without a record", async () => {
    const device = await newDevice();
    const left = [
      await storeSession({ device, status: "pending", submittedAt: now, record: null }),
      await storeSession({
        device,
        status: "refused",
        submittedAt: now,
        record: null,
        issues: [{ path: "game", message: "isn't in the catalog" }],
      }),
      await storeSession({ device, status: "hidden", submittedAt: now, record: null }),
    ].map((record) => record.id);
    const kept = await storeSession({ device, status: "hidden", submittedAt: now });
    const seen = (await exportAll()).sessions.map((session) => session.id);
    expect(seen).toContain(kept.id);
    expect(seen.filter((id) => left.includes(id))).toEqual([]);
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
  test("refuses to act on a session row whose columns don't fit its status", async () => {
    const device = await newDevice();
    const broken = [
      { device, status: "held", submittedAt: now, record: null },
      { device, status: "pending", submittedAt: now, issues: [{ path: "", message: "no" }] },
    ] as const;
    for (const stored of broken) {
      const { id } = await storeSession(stored);
      const response = await post(`/v1/admin/sessions/${id}/approve`, env.ADMIN_TOKEN);
      expect(response.status).toBe(500);
      expect(await statusOf(id)).toBe(stored.status);
    }
  });

  test("lists held sessions with each pair next to its median", async () => {
    const device = await newDevice();
    const pairs = [
      { a: "purple-turnip@v25.1.0", b: "stock", logRatio: Math.log(4), medianLogRatio: 0.2 },
    ];
    const record = await storeSession({
      device,
      status: "held",
      submittedAt: now,
      holdPairs: pairs,
    });
    const response = await get("/v1/admin/held", env.ADMIN_TOKEN);
    expect(response.status).toBe(200);
    const held = z.array(heldSessionSchema).parse(await response.json());
    expect(held.find((session) => session.id === record.id)).toEqual({
      id: record.id,
      device: await pseudonymFor(device.deviceKey),
      submittedAt: now.toISOString(),
      console: record.console,
      player: record.player,
      app: null,
      game: record.game,
      pairs,
    });
  });

  test.each([
    ["a held session", "held", true, "accepted"],
    ["a hidden session with a record", "hidden", true, "accepted"],
    ["a session hidden while pending", "hidden", false, "pending"],
  ] as const)("approving %s makes it %s", async (_name, status, withRecord, expected) => {
    const device = await newDevice();
    const record = await storeSession({
      device,
      status,
      submittedAt: now,
      ...(withRecord ? {} : { record: null, id: crypto.randomUUID() }),
    });
    const response = await post(`/v1/admin/sessions/${record.id}/approve`, env.ADMIN_TOKEN);
    expect(receivedSchema.parse(await response.json())).toEqual({
      id: record.id,
      status: expected,
    });
    expect(await statusOf(record.id)).toBe(expected);
  });

  test("approving a refused session that was hidden answers 409 and keeps its issues", async () => {
    const device = await newDevice();
    const id = crypto.randomUUID();
    const issues = [{ path: "game", message: "isn't in the catalog" }];
    await storeSession({ device, status: "hidden", submittedAt: now, record: null, issues, id });
    const response = await post(`/v1/admin/sessions/${id}/approve`, env.ADMIN_TOKEN);
    expect(response.status).toBe(409);
    expect(await statusOf(id)).toBe("hidden");
  });

  test.each(["pending", "accepted", "refused"] as const)(
    "approving a %s session answers 409",
    async (status) => {
      const device = await newDevice();
      const record = await storeSession({
        device,
        status,
        submittedAt: now,
        ...(status === "accepted" ? {} : { record: null, id: crypto.randomUUID() }),
        ...(status === "refused" ? { issues: [{ path: "game", message: "isn't there" }] } : {}),
      });
      const response = await post(`/v1/admin/sessions/${record.id}/approve`, env.ADMIN_TOKEN);
      expect(response.status).toBe(409);
      expect(await statusOf(record.id)).toBe(status);
    },
  );

  test("a request for a player the catalog lacks can be hidden and shown, never accepted", async () => {
    const device = await newDevice();
    const record = toRecord(typedSubmission({ ...VITA_NEXT, deviceKey: device.deviceKey }));
    await storeSession({ device, status: "held", submittedAt: now, record, holdPairs: [] });
    const listed = z
      .array(heldSessionSchema)
      .parse(await (await get("/v1/admin/held", env.ADMIN_TOKEN)).json());
    expect(listed.find((session) => session.id === record.id)?.app).toEqual(VITA_NEXT.app);
    const path = `/v1/admin/sessions/${record.id}`;
    const refused = await post(`${path}/approve`, env.ADMIN_TOKEN);
    expect(refused.status).toBe(409);
    expect(apiErrorSchema.parse(await refused.json()).message).toBe(
      "This session's app isn't in the catalog yet.",
    );
    await post(`${path}/hide`, env.ADMIN_TOKEN);
    const shown = await post(`${path}/approve`, env.ADMIN_TOKEN);
    expect(receivedSchema.parse(await shown.json())).toEqual({ id: record.id, status: "held" });
    expect(await statusOf(record.id)).toBe("held");
  });

  test("hiding a session marks it hidden", async () => {
    const record = await storeSession({
      device: await newDevice(),
      status: "accepted",
      submittedAt: now,
    });
    const response = await post(`/v1/admin/sessions/${record.id}/hide`, env.ADMIN_TOKEN);
    expect(receivedSchema.parse(await response.json())).toEqual({
      id: record.id,
      status: "hidden",
    });
    expect(await statusOf(record.id)).toBe("hidden");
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
