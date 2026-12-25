import {
  apiErrorSchema,
  exportPageSchema,
  heldSessionSchema,
  pendingPageSchema,
  receivedSchema,
  sessionStatusSchema,
  toRecord,
  workerFailuresSchema,
  type IntakeResult,
  type SessionRecord,
} from "@muninn/shared";
import { env } from "cloudflare:workers";
import { afterEach, describe, expect, test, vi } from "vitest";
import { z } from "zod";

import { API, VITA_NEXT, storeSession, testClient, typedSubmission } from "../test/fixtures.js";

import { createApp } from "./app.js";
import { rawKey } from "./sessions.js";

const START = new Date("2026-12-10T12:00:00Z");
const MINUTE_MS = 60_000;
/** R2_BUDGET_PERCENT is 80 in wrangler.jsonc. */
const CLASS_B_LIMIT = 8_000_000;
const PAGE_SIZE = 50;
const MAX_RESULT_BYTES = 65_536;

let now = START;
const app = createApp(() => now);
const { newDevice, send } = testClient(app, () => now);

afterEach(async () => {
  now = START;
  await env.DB.prepare("DELETE FROM r2_budget WHERE kind != 'storage'").run();
});

function call(method: string, path: string, token: string, body?: string): Promise<Response> {
  return app.fetch(
    new Request(`${API}${path}`, {
      method,
      headers: { Authorization: `Bearer ${token}` },
      ...(body === undefined ? {} : { body }),
    }),
    env,
  );
}

function report(id: string, result: unknown): Promise<Response> {
  return call("POST", `/v1/intake/sessions/${id}`, env.INTAKE_TOKEN, JSON.stringify(result));
}

async function errorOf(response: Response) {
  return apiErrorSchema.parse(await response.json());
}

async function storageUsed(): Promise<number> {
  const row = await env.DB.prepare(
    "SELECT used FROM r2_budget WHERE kind = 'storage' AND day = ''",
  ).first<{ used: number }>();
  return row?.used ?? 0;
}

/** Uploads a session and returns the record the hourly check would make of it. */
async function uploaded(): Promise<{ id: string; record: SessionRecord; bytes: Uint8Array }> {
  const device = await newDevice();
  const session = typedSubmission({ deviceKey: device.deviceKey, signedAt: now.toISOString() });
  const { bytes } = await send(device, session);
  return { id: session.id, record: toRecord(session), bytes };
}

async function exportedIds(): Promise<string[]> {
  const ids: string[] = [];
  let after: string | null = "";
  while (after !== null) {
    const response = await call("GET", `/v1/export/sessions?after=${after}`, env.EXPORT_TOKEN);
    const page = exportPageSchema.parse(await response.json());
    ids.push(...page.sessions.map((session) => session.id));
    after = page.next;
  }
  return ids;
}

describe("intake endpoints", () => {
  test("refuse every caller without the intake token", async () => {
    const id = crypto.randomUUID();
    for (const token of ["", "wrong", env.EXPORT_TOKEN]) {
      for (const [method, path] of [
        ["GET", "/v1/intake/pending"],
        ["GET", `/v1/intake/sessions/${id}/raw`],
        ["POST", `/v1/intake/sessions/${id}`],
      ] as const) {
        const response = await call(method, path, token, method === "POST" ? "{}" : undefined);
        expect({ path, status: response.status }).toEqual({ path, status: 401 });
      }
    }
  });

  test("list pending sessions once 5 minutes old, by id, 50 a page", async () => {
    const device = await newDevice();
    const old = new Date(START.getTime() - 10 * MINUTE_MS);
    const listed: string[] = [];
    for (let index = 0; index < PAGE_SIZE + 5; index += 1) {
      const id = crypto.randomUUID();
      await storeSession({ device, status: "pending", submittedAt: old, record: null, id });
      listed.push(id);
    }
    const fresh = crypto.randomUUID();
    await storeSession({ device, status: "pending", submittedAt: START, record: null, id: fresh });
    const checked = (await storeSession({ device, status: "accepted", submittedAt: old })).id;
    const seen: string[] = [];
    const sizes: number[] = [];
    let after: string | null = "";
    while (after !== null) {
      const response = await call("GET", `/v1/intake/pending?after=${after}`, env.INTAKE_TOKEN);
      const page = pendingPageSchema.parse(await response.json());
      sizes.push(page.sessions.length);
      seen.push(...page.sessions.map((session) => session.id));
      after = page.next;
    }
    expect(sizes[0]).toBe(PAGE_SIZE);
    expect(seen).toEqual([...seen].sort());
    expect(seen).toEqual(expect.arrayContaining(listed));
    expect(seen).not.toContain(fresh);
    expect(seen).not.toContain(checked);
  });

  test("serve a pending session's bytes", async () => {
    const { id, bytes } = await uploaded();
    const response = await call("GET", `/v1/intake/sessions/${id}/raw`, env.INTAKE_TOKEN);
    expect(response.status).toBe(200);
    expect(response.headers.get("Content-Type")).toBe("application/gzip");
    expect(new Uint8Array(await response.arrayBuffer())).toEqual(bytes);
  });

  test("answer 404 for a missing file", async () => {
    const response = await call(
      "GET",
      `/v1/intake/sessions/${crypto.randomUUID()}/raw`,
      env.INTAKE_TOKEN,
    );
    expect(response.status).toBe(404);
  });

  test("answer 503 without reading R2 when the read budget is used up", async () => {
    const { id } = await uploaded();
    await env.DB.prepare("INSERT INTO r2_budget (kind, day, used) VALUES ('class-b', ?, ?)")
      .bind("2026-12-10", CLASS_B_LIMIT)
      .run();
    const get = vi.spyOn(env.SESSIONS, "get");
    const response = await call("GET", `/v1/intake/sessions/${id}/raw`, env.INTAKE_TOKEN);
    expect(response.status).toBe(503);
    expect((await errorOf(response)).error).toBe("over_budget");
    expect(get).not.toHaveBeenCalled();
  });

  test("record an accepted result, which the export then sends", async () => {
    const { id, record } = await uploaded();
    const response = await report(id, { status: "accepted", record });
    expect(receivedSchema.parse(await response.json())).toEqual({ id, status: "accepted" });
    expect(await exportedIds()).toContain(id);
  });

  test("record a held result, which the held list shows with its pairs", async () => {
    const { id, record } = await uploaded();
    const pairs = [{ a: "purple-turnip@v25.1.0", b: "stock", logRatio: 1.5, medianLogRatio: 0 }];
    expect((await report(id, { status: "held", record, pairs })).status).toBe(200);
    const response = await call("GET", "/v1/admin/held", env.ADMIN_TOKEN);
    const held = z.array(heldSessionSchema).parse(await response.json());
    expect(held.find((session) => session.id === id)?.pairs).toEqual(pairs);
  });

  test("record a refusal, delete the file and free its bytes", async () => {
    const { id, bytes } = await uploaded();
    const before = await storageUsed();
    const issues = [{ path: "game", message: "isn't in the catalog" }];
    const result: IntakeResult = { status: "refused", issues };
    expect((await report(id, result)).status).toBe(200);
    expect(await env.SESSIONS.get(rawKey(id))).toBeNull();
    expect(await storageUsed()).toBe(before - bytes.byteLength);
    const status = await app.fetch(new Request(`${API}/v1/sessions/${id}`), env);
    expect(sessionStatusSchema.parse(await status.json())).toEqual({
      id,
      status: "refused",
      issues,
    });
  });

  test("answer 409 for a session that isn't pending, such as one hidden while pending", async () => {
    const { id, record } = await uploaded();
    expect((await call("POST", `/v1/admin/sessions/${id}/hide`, env.ADMIN_TOKEN)).status).toBe(200);
    const before = await storageUsed();
    const refused = await report(id, { status: "refused", issues: [{ path: "", message: "no" }] });
    expect(refused.status).toBe(409);
    expect((await report(id, { status: "accepted", record })).status).toBe(409);
    expect(await env.SESSIONS.get(rawKey(id))).not.toBeNull();
    expect(await storageUsed()).toBe(before);
    expect(await exportedIds()).not.toContain(id);
  });

  test("free a refused session's bytes once, even when deleting its file failed", async () => {
    const { id, bytes } = await uploaded();
    const before = await storageUsed();
    const refusal = { status: "refused", issues: [{ path: "", message: "no" }] };
    vi.spyOn(env.SESSIONS, "delete").mockRejectedValueOnce(new Error("R2 is down"));
    expect((await report(id, refusal)).status).toBe(500);
    expect(await storageUsed()).toBe(before);
    const retried = await report(id, refusal);
    expect(receivedSchema.parse(await retried.json())).toEqual({ id, status: "refused" });
    expect(await env.SESSIONS.get(rawKey(id))).toBeNull();
    expect(await storageUsed()).toBe(before - bytes.byteLength);
    expect((await report(id, refusal)).status).toBe(200);
    expect(await storageUsed()).toBe(before - bytes.byteLength);
  });

  test("the next check frees a refused session whose file delete failed", async () => {
    const { id, bytes } = await uploaded();
    const before = await storageUsed();
    vi.spyOn(env.SESSIONS, "delete").mockRejectedValueOnce(new Error("R2 is down"));
    await report(id, { status: "refused", issues: [{ path: "", message: "no" }] });
    expect((await call("GET", "/v1/intake/pending?after=", env.INTAKE_TOKEN)).status).toBe(200);
    expect(await env.SESSIONS.get(rawKey(id))).toBeNull();
    expect(await storageUsed()).toBe(before - bytes.byteLength);
  });

  test("answer 409 and keep the file when a hide lands between the read and the refusal", async () => {
    const { id } = await uploaded();
    const before = await storageUsed();
    const prepare = env.DB.prepare.bind(env.DB);
    vi.spyOn(env.DB, "prepare").mockImplementation((query) => {
      const statement = prepare(query);
      if (!query.startsWith("UPDATE sessions SET status = 'refused'")) {
        return statement;
      }
      // The admin hides the session just before the refusal's update runs.
      const bind = statement.bind.bind(statement);
      vi.spyOn(statement, "bind").mockImplementation((...values) => {
        const bound = bind(...values);
        const run = bound.run.bind(bound);
        vi.spyOn(bound, "run").mockImplementation(async () => {
          await prepare("UPDATE sessions SET status = 'hidden' WHERE id = ?").bind(id).run();
          return run();
        });
        return bound;
      });
      return statement;
    });
    const refused = await report(id, { status: "refused", issues: [{ path: "", message: "no" }] });
    vi.restoreAllMocks();
    expect(refused.status).toBe(409);
    expect(await env.SESSIONS.get(rawKey(id))).not.toBeNull();
    expect(await storageUsed()).toBe(before);
  });

  test("refuse a record whose id or device doesn't match the session", async () => {
    const { id, record } = await uploaded();
    for (const wrong of [
      { ...record, id: crypto.randomUUID() },
      { ...record, deviceKey: "b".repeat(64) },
    ]) {
      const response = await report(id, { status: "accepted", record: wrong });
      expect(response.status).toBe(400);
      expect((await errorOf(response)).error).toBe("invalid_body");
    }
  });

  test("refuse a result that doesn't match the schema, or is too large", async () => {
    const { id } = await uploaded();
    expect((await report(id, { status: "accepted" })).status).toBe(400);
    const huge = await call(
      "POST",
      `/v1/intake/sessions/${id}`,
      env.INTAKE_TOKEN,
      " ".repeat(MAX_RESULT_BYTES + 1),
    );
    expect(huge.status).toBe(413);
  });

  test("answer 404 for an unknown session", async () => {
    const record = toRecord(typedSubmission());
    expect((await report(record.id, { status: "accepted", record })).status).toBe(404);
  });
});

describe("a held request for a player the catalog lacked", () => {
  /** Stores one, with the record the hourly check would send once its player is known. */
  async function heldRequest(status: "held" | "hidden" = "held") {
    const device = await newDevice();
    const session = typedSubmission({ ...VITA_NEXT, deviceKey: device.deviceKey });
    const record = toRecord(session);
    await storeSession({ device, status, submittedAt: START, record });
    const { app: named, ...rest } = record;
    expect(named).toEqual(VITA_NEXT.app);
    return { id: session.id, record, moved: { ...rest, player: "eden-duo" } };
  }

  async function stored(id: string) {
    return env.DB.prepare("SELECT status, record, hold_pairs FROM sessions WHERE id = ?")
      .bind(id)
      .first<{ status: string; record: string; hold_pairs: string | null }>();
  }

  test("becomes that player's session, accepted or held", async () => {
    const pairs = [{ a: "purple-turnip@v25.1.0", b: "stock", logRatio: 2, medianLogRatio: 0 }];
    const results = { accepted: {}, held: { pairs } };
    for (const [status, extra] of Object.entries(results)) {
      const { id, moved } = await heldRequest();
      const response = await report(id, { status, record: moved, ...extra });
      expect(receivedSchema.parse(await response.json())).toEqual({ id, status });
      const row = await stored(id);
      expect(row?.status).toBe(status);
      expect(JSON.parse(row?.record ?? "")).toEqual(moved);
      expect(JSON.parse(row?.hold_pairs ?? "null")).toEqual(status === "held" ? pairs : null);
      expect((await report(id, { status, record: moved, ...extra })).status).toBe(409);
    }
  });

  test("stays as it is for a refusal, a record without a player, or once hidden", async () => {
    const { id, record, moved } = await heldRequest();
    const before = await stored(id);
    const refusal = { status: "refused", issues: [{ path: "game", message: "isn't there" }] };
    for (const result of [refusal, { status: "held", record, pairs: [] }]) {
      expect((await report(id, result)).status).toBe(409);
      expect(await stored(id)).toEqual(before);
    }
    const hidden = await heldRequest("hidden");
    const late = await report(hidden.id, { status: "accepted", record: hidden.moved });
    expect(late.status).toBe(409);
    expect((await stored(hidden.id))?.status).toBe("hidden");
    const other = await heldRequest();
    expect((await report(id, { status: "accepted", record: other.moved })).status).toBe(400);
    expect((await report(id, { status: "accepted", record: moved })).status).toBe(200);
  });

  test("can't be accepted while it has no player", async () => {
    const device = await newDevice();
    const session = typedSubmission({ ...VITA_NEXT, deviceKey: device.deviceKey });
    await send(device, session);
    const record = toRecord({ ...session, signedAt: now.toISOString() });
    const response = await report(session.id, { status: "accepted", record });
    expect(response.status).toBe(409);
    expect((await errorOf(response)).message).toBe("This session's app isn't in the catalog yet.");
    expect((await report(session.id, { status: "held", record, pairs: [] })).status).toBe(200);
  });
});

describe("GET /v1/intake/failures", () => {
  afterEach(async () => {
    await env.DB.prepare("DELETE FROM failures").run();
  });

  test("needs the intake token", async () => {
    const response = await call("GET", "/v1/intake/failures", env.EXPORT_TOKEN);
    expect(response.status).toBe(401);
  });

  test("lists the last week's counts by day, with nothing about the requests", async () => {
    const rows: [string, string, number][] = [
      ["error", "2026-12-03", 9],
      ["error", "2026-12-04", 2],
      ["upload_refused", "2026-12-10", 1],
      ["error", "2026-12-10", 3],
    ];
    for (const [kind, day, count] of rows) {
      await env.DB.prepare("INSERT INTO failures (kind, day, count) VALUES (?, ?, ?)")
        .bind(kind, day, count)
        .run();
    }
    const response = await call("GET", "/v1/intake/failures", env.INTAKE_TOKEN);
    expect(response.status).toBe(200);
    expect(workerFailuresSchema.parse(await response.json())).toEqual({
      days: [
        { day: "2026-12-04", kind: "error", count: 2 },
        { day: "2026-12-10", kind: "error", count: 3 },
        { day: "2026-12-10", kind: "upload_refused", count: 1 },
      ],
    });
  });
});
