import {
  MAX_UPLOAD_BYTES,
  apiErrorSchema,
  deviceKey,
  receivedSchema,
  sessionStatusSchema,
} from "@muninn/shared";
import { env } from "cloudflare:workers";
import { afterEach, describe, expect, test, vi } from "vitest";

import {
  API,
  gzip,
  newIp,
  newKeyPair,
  signBody,
  storeSession,
  testClient,
  typedSubmission,
} from "../test/fixtures.js";

import { createApp } from "./app.js";
import { rawKey } from "./sessions.js";

const START = new Date("2026-12-10T12:00:00Z");
const DAY_MS = 86_400_000;
const MINUTE_MS = 60_000;
/** R2_BUDGET_PERCENT is 80 in wrangler.jsonc. */
const CLASS_A_LIMIT = 800_000;
const STORAGE_LIMIT = 8_000_000_000;

let now = START;
const app = createApp(() => now);
const { newDevice, put, send } = testClient(app, () => now);

afterEach(async () => {
  now = START;
  await env.DB.prepare("DELETE FROM r2_budget").run();
  await env.DB.prepare("DELETE FROM failures").run();
});

async function refusedUploads(day: string): Promise<number> {
  const row = await env.DB.prepare(
    "SELECT count FROM failures WHERE kind = 'upload_refused' AND day = ?",
  )
    .bind(day)
    .first<{ count: number }>();
  return row?.count ?? 0;
}

async function errorOf(response: Response) {
  return apiErrorSchema.parse(await response.json());
}

async function stored(id: string): Promise<Uint8Array | null> {
  const object = await env.SESSIONS.get(rawKey(id));
  return object === null ? null : new Uint8Array(await object.arrayBuffer());
}

async function budgetUsed(kind: string): Promise<number> {
  const row = await env.DB.prepare("SELECT SUM(used) AS used FROM r2_budget WHERE kind = ?")
    .bind(kind)
    .first<{ used: number | null }>();
  return row?.used ?? 0;
}

function getStatus(id: string): Promise<Response> {
  const headers = { "CF-Connecting-IP": newIp() };
  return app.fetch(new Request(`${API}/v1/sessions/${id}`, { headers }), env);
}

describe("PUT /v1/sessions/<id>", () => {
  test("stores a signed session unread and answers 202 pending", async () => {
    const { response, id, bytes } = await send(await newDevice());
    expect(response.status).toBe(202);
    expect(receivedSchema.parse(await response.json())).toEqual({ id, status: "pending" });
    expect(await stored(id)).toEqual(bytes);
    expect((await env.SESSIONS.head(rawKey(id)))?.httpMetadata?.contentType).toBe(
      "application/gzip",
    );
    const status = sessionStatusSchema.parse(await (await getStatus(id)).json());
    expect(status).toEqual({ id, status: "pending" });
  });

  test("never reads the body, so any signed bytes are stored", async () => {
    const id = crypto.randomUUID();
    const response = await put(await newDevice(), id, new Uint8Array([1, 2, 3]));
    expect(response.status).toBe(202);
    expect(await stored(id)).toEqual(new Uint8Array([1, 2, 3]));
  });

  test("answers a retry with the stored status without storing it again", async () => {
    const device = await newDevice();
    const session = typedSubmission();
    const first = await send(device, session);
    const classA = await budgetUsed("class-a");
    const storage = await budgetUsed("storage");
    now = new Date(START.getTime() + MINUTE_MS);
    const retry = await send(device, session);
    expect(retry.bytes).not.toEqual(first.bytes);
    expect(retry.response.status).toBe(200);
    expect(receivedSchema.parse(await retry.response.json())).toEqual({
      id: session.id,
      status: "pending",
    });
    expect(await stored(session.id)).toEqual(first.bytes);
    expect(await budgetUsed("class-a")).toBe(classA);
    expect(await budgetUsed("storage")).toBe(storage);
  });

  test("answers 409 when another device used the id", async () => {
    const session = typedSubmission();
    const first = await send(await newDevice(), session);
    const other = await send(await newDevice(), session);
    expect(other.response.status).toBe(409);
    expect((await errorOf(other.response)).error).toBe("conflict");
    expect(await stored(session.id)).toEqual(first.bytes);
  });

  test("refuses the 21st session in 24 hours, counting refused ones and not older ones", async () => {
    const device = await newDevice();
    const dayAgo = new Date(START.getTime() - DAY_MS - MINUTE_MS);
    await storeSession({ device, status: "accepted", submittedAt: dayAgo });
    for (let index = 0; index < 19; index += 1) {
      expect((await send(device)).response.status).toBe(202);
    }
    const issues = [{ path: "game", message: "isn't in the catalog" }];
    await storeSession({ device, status: "refused", submittedAt: START, record: null, issues });
    const over = await send(device);
    expect(over.response.status).toBe(429);
    expect((await errorOf(over.response)).error).toBe("daily_limit");
    expect(await stored(over.id)).toBeNull();
  });

  test("refuses an unknown device, a bad signature, and a body over MAX_UPLOAD_BYTES", async () => {
    const device = await newDevice();
    const bytes = await gzip("{}");
    const cases: [Promise<Response>, number, string][] = [
      [
        put({ ...device, deviceKey: deviceKey.parse("b".repeat(64)) }, crypto.randomUUID(), bytes),
        401,
        "unknown_device",
      ],
      [put(device, crypto.randomUUID(), bytes, await newKeyPair()), 401, "bad_signature"],
      [put(device, crypto.randomUUID(), new Uint8Array(MAX_UPLOAD_BYTES + 1)), 413, "too_large"],
    ];
    for (const [pending, status, code] of cases) {
      const response = await pending;
      expect(response.status).toBe(status);
      expect((await errorOf(response)).error).toBe(code);
    }
  });

  test("refuses an upload without its device or signature header", async () => {
    const device = await newDevice();
    const bytes = await gzip("{}");
    const signature = await signBody(bytes, device.keys);
    const cases: [Record<string, string>, string][] = [
      [{ "Muninn-Signature": signature }, "unknown_device"],
      [{ "Muninn-Device": device.deviceKey }, "bad_signature"],
    ];
    for (const [headers, code] of cases) {
      const response = await app.fetch(
        new Request(`${API}/v1/sessions/${crypto.randomUUID()}`, {
          method: "PUT",
          body: bytes,
          headers: { ...headers, "CF-Connecting-IP": device.ip },
        }),
        env,
      );
      expect(response.status).toBe(401);
      expect((await errorOf(response)).error).toBe(code);
    }
  });

  test("refuses a Content-Length over the limit without reading the body", async () => {
    let pulled = false;
    const body = new ReadableStream<Uint8Array>(
      {
        pull(controller) {
          pulled = true;
          controller.close();
        },
      },
      { highWaterMark: 0 },
    );
    const request = new Request(`${API}/v1/sessions/${crypto.randomUUID()}`, {
      method: "PUT",
      body,
      headers: { "Content-Length": String(MAX_UPLOAD_BYTES + 1), "CF-Connecting-IP": newIp() },
    });
    const response = await app.fetch(request, env);
    expect(response.status).toBe(413);
    expect((await errorOf(response)).error).toBe("too_large");
    expect(pulled).toBe(false);
  });

  test("answers 503 without writing to R2 when the upload budget is used up", async () => {
    const device = await newDevice();
    await env.DB.prepare("INSERT INTO r2_budget (kind, day, used) VALUES ('class-a', ?, ?)")
      .bind("2026-12-10", CLASS_A_LIMIT)
      .run();
    const noOperations = await send(device);
    expect(noOperations.response.status).toBe(503);
    expect((await errorOf(noOperations.response)).error).toBe("over_budget");
    expect(await stored(noOperations.id)).toBeNull();
    expect(await budgetUsed("storage")).toBe(0);
    expect((await getStatus(noOperations.id)).status).toBe(404);

    await env.DB.prepare("DELETE FROM r2_budget").run();
    await env.DB.prepare("INSERT INTO r2_budget (kind, day, used) VALUES ('storage', '', ?)")
      .bind(STORAGE_LIMIT)
      .run();
    const noSpace = await send(device);
    expect(noSpace.response.status).toBe(503);
    expect(await stored(noSpace.id)).toBeNull();
    expect(await budgetUsed("class-a")).toBe(0);
    expect(await refusedUploads("2026-12-10")).toBe(2);
  });

  test("removes the row and frees the bytes when R2 fails", async () => {
    const device = await newDevice();
    vi.spyOn(env.SESSIONS, "put").mockRejectedValueOnce(new Error("R2 is down"));
    const session = typedSubmission();
    const { response } = await send(device, session);
    expect(response.status).toBe(500);
    expect((await errorOf(response)).error).toBe("internal");
    expect((await getStatus(session.id)).status).toBe(404);
    expect(await budgetUsed("storage")).toBe(0);
  });

  test.each([
    ["the storage reservation", 0],
    ["the upload reservation", 1],
  ])("removes the row and frees the bytes when D1 fails during %s", async (_name, failing) => {
    const device = await newDevice();
    const batch = env.DB.batch.bind(env.DB);
    let calls = 0;
    vi.spyOn(env.DB, "batch").mockImplementation((statements) => {
      calls += 1;
      return calls - 1 === failing ? Promise.reject(new Error("D1 is down")) : batch(statements);
    });
    const session = typedSubmission();
    expect((await send(device, session)).response.status).toBe(500);
    vi.restoreAllMocks();
    expect((await getStatus(session.id)).status).toBe(404);
    expect(await budgetUsed("storage")).toBe(0);
    expect(await stored(session.id)).toBeNull();
  });

  test("stores the file again when a retry finds its pending row without one", async () => {
    const device = await newDevice();
    const session = typedSubmission();
    const first = await send(device, session);
    expect(first.response.status).toBe(202);
    await env.SESSIONS.delete(rawKey(session.id));
    const retry = await send(device, session);
    expect(retry.response.status).toBe(202);
    expect(receivedSchema.parse(await retry.response.json())).toEqual({
      id: session.id,
      status: "pending",
    });
    expect(await stored(session.id)).toEqual(new Uint8Array(retry.bytes));
  });

  test("takes two copies sent at once as an upload and a retry", async () => {
    const device = await newDevice();
    const session = typedSubmission({ deviceKey: device.deviceKey, signedAt: START.toISOString() });
    const bytes = await gzip(JSON.stringify(session));
    const answers = await Promise.all([
      put(device, session.id, bytes),
      put(device, session.id, bytes),
    ]);
    expect(answers.map((response) => response.status).sort()).toEqual([200, 202]);
  });

  test("has nothing at an uppercase id", async () => {
    const response = await put(
      await newDevice(),
      crypto.randomUUID().toUpperCase(),
      await gzip("{}"),
    );
    expect(response.status).toBe(404);
  });
});

describe("GET /v1/sessions/<id>", () => {
  test("answers 404 for an unknown id", async () => {
    const response = await getStatus(crypto.randomUUID());
    expect(response.status).toBe(404);
    expect((await errorOf(response)).error).toBe("not_found");
  });

  test("shows why a session was refused", async () => {
    const device = await newDevice();
    const issues = [{ path: "thorModel", message: "isn't in the catalog" }];
    const id = crypto.randomUUID();
    await storeSession({
      device,
      status: "refused",
      submittedAt: START,
      record: null,
      issues,
      id,
    });
    expect(sessionStatusSchema.parse(await (await getStatus(id)).json())).toEqual({
      id,
      status: "refused",
      issues,
    });
  });
});
