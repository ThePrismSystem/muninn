import { MAX_BODY_BYTES, acceptedSchema, apiErrorSchema, registeredSchema } from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";

import {
  API,
  newAndroidId,
  newIp,
  newKeyPair,
  recordedSubmission,
  registrationBody,
  signedPost,
  testBundle,
  typedSubmission,
  type TestKeyPair,
  type TypedSubmission,
} from "../test/fixtures.js";

import { createApp } from "./app.js";

const HOUR_MS = 3_600_000;
const DAY_MS = 24 * HOUR_MS;
let now = new Date("2026-12-10T12:00:00Z");
const app = createApp(testBundle, () => now);

interface Device {
  readonly keys: TestKeyPair;
  readonly deviceKey: string;
  readonly androidId: string;
}

async function newDevice(androidId = newAndroidId()): Promise<Device> {
  const keys = await newKeyPair();
  const request = await signedPost("/v1/devices", registrationBody(keys, androidId, now), keys, {
    "CF-Connecting-IP": newIp(),
  });
  const { deviceKey } = registeredSchema.parse(await (await app.fetch(request, env)).json());
  return { keys, deviceKey, androidId };
}

function sessionRequest(device: Device, body: string, keys = device.keys): Promise<Request> {
  return signedPost("/v1/sessions", body, keys, { "Muninn-Device": device.deviceKey });
}

async function submit(device: Device, session: object): Promise<Response> {
  const body = JSON.stringify({
    ...session,
    deviceKey: device.deviceKey,
    signedAt: now.toISOString(),
  });
  return app.fetch(await sessionRequest(device, body), env);
}

async function errorOf(response: Response) {
  return apiErrorSchema.parse(await response.json());
}

/** A typed session comparing stock with one release of purple-turnip, scored on averages. */
function versus(stockFps: number, customFps: number, release: string): TypedSubmission {
  const session = typedSubmission({}, [stockFps, customFps]);
  const [stock, custom] = session.runs;
  if (stock === undefined || custom === undefined) {
    throw new Error("typedSubmission has two runs");
  }
  return {
    ...session,
    runs: [stock, { ...custom, driver: { kind: "custom", source: "purple-turnip", release } }],
  };
}

async function statusOf(device: Device, session: object): Promise<string> {
  const response = await submit(device, session);
  expect(response.status).toBe(201);
  return acceptedSchema.parse(await response.json()).status;
}

const PLUS_20 = [50, 60] as const;
const PLUS_40 = [60 / 1.4, 60] as const;
const PLUS_300 = [15, 60] as const;

describe("POST /v1/sessions", () => {
  test("stores a valid recorded and typed session exactly as signed", async () => {
    const device = await newDevice();
    for (const session of [recordedSubmission(), typedSubmission()]) {
      const body = JSON.stringify({
        ...session,
        deviceKey: device.deviceKey,
        signedAt: now.toISOString(),
      });
      const response = await app.fetch(await sessionRequest(device, body), env);
      expect(response.status).toBe(201);
      expect(acceptedSchema.parse(await response.json())).toEqual({
        id: session.id,
        status: "accepted",
      });
      const row = await env.DB.prepare(
        "SELECT body, submitted_at, status FROM sessions WHERE id = ?",
      )
        .bind(session.id)
        .first();
      expect(row).toEqual({ body, submitted_at: now.toISOString(), status: "accepted" });
    }
  });

  test("refuses each kind of bad request with its own code", async () => {
    const device = await newDevice();
    const other = await newDevice();
    const valid = (): string =>
      JSON.stringify({
        ...typedSubmission(),
        deviceKey: device.deviceKey,
        signedAt: now.toISOString(),
      });
    const cases: [string, Request, number, string][] = [
      ["too large", await sessionRequest(device, "x".repeat(MAX_BODY_BYTES + 1)), 413, "too_large"],
      [
        "unknown device",
        await signedPost("/v1/sessions", valid(), device.keys, { "Muninn-Device": "f".repeat(64) }),
        401,
        "unknown_device",
      ],
      [
        "no device header",
        await signedPost("/v1/sessions", valid(), device.keys),
        401,
        "unknown_device",
      ],
      ["another key", await sessionRequest(device, valid(), other.keys), 401, "bad_signature"],
      ["not JSON", await sessionRequest(device, "{"), 400, "invalid_json"],
      [
        "not a session",
        await sessionRequest(device, JSON.stringify({ id: 1 })),
        400,
        "invalid_body",
      ],
      [
        "another device's key in the body",
        await sessionRequest(
          device,
          JSON.stringify({
            ...typedSubmission(),
            deviceKey: other.deviceKey,
            signedAt: now.toISOString(),
          }),
        ),
        400,
        "invalid_body",
      ],
      [
        "a stale signature",
        await sessionRequest(
          device,
          JSON.stringify({
            ...typedSubmission(),
            deviceKey: device.deviceKey,
            signedAt: new Date(now.getTime() - HOUR_MS).toISOString(),
          }),
        ),
        401,
        "stale_signature",
      ],
      [
        "a broken rule",
        await sessionRequest(
          device,
          JSON.stringify({
            ...typedSubmission({}, [30, 130]),
            deviceKey: device.deviceKey,
            signedAt: now.toISOString(),
          }),
        ),
        422,
        "invalid_session",
      ],
    ];
    for (const [name, request, status, code] of cases) {
      const response = await app.fetch(request, env);
      expect({ name, status: response.status, code: (await errorOf(response)).error }).toEqual({
        name,
        status,
        code,
      });
    }
  });

  test("names the broken rules", async () => {
    const device = await newDevice();
    const error = await errorOf(await submit(device, typedSubmission({}, [30, 130])));
    expect(error.issues).toEqual([
      { path: "runs.1.averageFps", message: "is above the panel's 120 Hz" },
    ]);
  });

  test("answers a retry with the stored status, stores it once and counts it once", async () => {
    const device = await newDevice();
    const session = typedSubmission();
    const body = JSON.stringify({
      ...session,
      deviceKey: device.deviceKey,
      signedAt: now.toISOString(),
    });
    const first = await sessionRequest(device, body);
    const retry = first.clone();
    const late = first.clone();
    expect((await app.fetch(first, env)).status).toBe(201);
    const second = await app.fetch(retry, env);
    expect(second.status).toBe(200);
    expect(acceptedSchema.parse(await second.json())).toEqual({
      id: session.id,
      status: "accepted",
    });
    now = new Date(now.getTime() + HOUR_MS);
    expect((await app.fetch(late, env)).status).toBe(200);
    const { count } = (await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM sessions WHERE device_key = ?",
    )
      .bind(device.deviceKey)
      .first<{ count: number }>()) ?? { count: -1 };
    expect(count).toBe(1);
  });

  test("refuses another device's session id", async () => {
    const owner = await newDevice();
    const other = await newDevice();
    const session = typedSubmission();
    expect((await submit(owner, session)).status).toBe(201);
    const response = await submit(other, session);
    expect(response.status).toBe(409);
    expect((await errorOf(response)).error).toBe("conflict");
  });

  test("allows 20 sessions per device in 24 hours", async () => {
    const device = await newDevice();
    const start = now;
    for (let index = 0; index < 20; index += 1) {
      expect((await submit(device, typedSubmission())).status).toBe(201);
    }
    const over = await submit(device, typedSubmission());
    expect(over.status).toBe(429);
    expect((await errorOf(over)).error).toBe("daily_limit");
    now = new Date(start.getTime() + DAY_MS);
    expect((await submit(device, typedSubmission())).status).toBe(201);
  });

  test("refuses the old key after a reinstall", async () => {
    const device = await newDevice();
    const reinstalled = await newDevice(device.androidId);
    expect(reinstalled.deviceKey).toBe(device.deviceKey);
    const response = await submit(device, typedSubmission());
    expect(response.status).toBe(401);
    expect((await errorOf(response)).error).toBe("bad_signature");
    expect((await submit(reinstalled, typedSubmission())).status).toBe(201);
  });
});

describe("holding outliers", () => {
  async function devicesAt(fps: readonly [number, number], release: string, count: number) {
    const devices = [];
    for (let index = 0; index < count; index += 1) {
      const device = await newDevice();
      expect(await statusOf(device, versus(fps[0], fps[1], release))).toBe("accepted");
      devices.push(device);
    }
    return devices;
  }

  async function pairRows(id: string): Promise<number> {
    const row = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM pair_ratios WHERE session_id = ?",
    )
      .bind(id)
      .first<{ count: number }>();
    return row?.count ?? -1;
  }

  test("holds a ratio over 3 times the median of three other devices, and keeps it out of the median", async () => {
    const release = crypto.randomUUID();
    await devicesAt(PLUS_20, release, 3);
    const outlier = versus(...PLUS_300, release);
    expect(await statusOf(await newDevice(), outlier)).toBe("held");
    expect(await pairRows(outlier.id)).toBe(0);
    const close = versus(...PLUS_40, release);
    expect(await statusOf(await newDevice(), close)).toBe("accepted");
    expect(await pairRows(close.id)).toBe(1);
  });

  test("holds nothing before three other devices have compared the pair", async () => {
    const release = crypto.randomUUID();
    await devicesAt(PLUS_20, release, 2);
    expect(await statusOf(await newDevice(), versus(...PLUS_300, release))).toBe("accepted");
  });

  test("gives each device one vote, so one busy device can't move the median", async () => {
    const release = crypto.randomUUID();
    const busy = await newDevice();
    for (let index = 0; index < 10; index += 1) {
      expect(await statusOf(busy, versus(...PLUS_300, release))).toBe("accepted");
    }
    await devicesAt(PLUS_20, release, 3);
    expect(await statusOf(await newDevice(), versus(...PLUS_20, release))).toBe("accepted");
    expect(await statusOf(await newDevice(), versus(...PLUS_300, release))).toBe("held");
  });

  test("leaves hidden devices out of the median", async () => {
    const release = crypto.randomUUID();
    const [hidden] = await devicesAt(PLUS_20, release, 3);
    await env.DB.prepare("UPDATE devices SET hidden = 1 WHERE device_key = ?")
      .bind(hidden?.deviceKey)
      .run();
    expect(await statusOf(await newDevice(), versus(...PLUS_300, release))).toBe("accepted");
  });
});

test("GET /v1/sessions is not allowed", async () => {
  expect((await app.fetch(new Request(`${API}/v1/sessions`), env)).status).toBe(405);
});
