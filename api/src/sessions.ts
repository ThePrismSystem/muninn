import { MAX_UPLOAD_BYTES, issueSchema, type SessionStatus } from "@muninn/shared";
import { z } from "zod";

import { releaseBytes, reserveBytes, reserveOperation } from "./budget.js";
import { verifySignature } from "./crypto.js";
import { countFailure } from "./failures.js";
import { apiError, json, readBytes, SIGNATURE_HEADER, STATUS } from "./http.js";

import type { Env, Handler } from "./app.js";

/** The header naming the uploading device by its device key. */
const DEVICE_HEADER = "Muninn-Device";
/** Sessions one device may upload in a day. */
const SESSIONS_PER_DAY = 20;
const DAY_MS = 86_400_000;

/** Where a session's gzip file lives in R2. */
export function rawKey(id: string): string {
  return `sessions/${id}.json.gz`;
}

export function overBudget(): Response {
  return apiError(
    "over_budget",
    "Muninn has used its storage budget for now. Keep the session and try again later.",
    STATUS.unavailable,
  );
}

/** A session in an app the catalog lacks can be held, but it has no player to count for. */
export function noPlayerYet(): Response {
  return apiError("conflict", "This session's app isn't in the catalog yet.", STATUS.conflict);
}

/**
 * The answer for a session id already stored: its status for its own device, else 409, and
 * whether it's this device's session still pending.
 */
async function storedAnswer(db: D1Database, id: string, deviceKey: string) {
  const stored = await db
    .prepare("SELECT device_key, status FROM sessions WHERE id = ?")
    .bind(id)
    .first<{ device_key: string; status: SessionStatus }>();
  if (stored === null) {
    return null;
  }
  const own = stored.device_key === deviceKey;
  return {
    ownPending: own && stored.status === "pending",
    response: own
      ? json({ id, status: stored.status })
      : apiError(
          "conflict",
          "Another device already sent a session with this id.",
          STATUS.conflict,
        ),
  };
}

/** Whether a pending session's file never reached R2. Asking R2 is a read, within the budget. */
async function fileMissing(env: Env, id: string, now: Date): Promise<boolean> {
  return (
    (await reserveOperation(env, "class-b", now)) && (await env.SESSIONS.head(rawKey(id))) === null
  );
}

async function forget(env: Env, id: string): Promise<void> {
  await env.DB.prepare("DELETE FROM sessions WHERE id = ? AND status = 'pending'").bind(id).run();
}

/**
 * PUT /v1/sessions/<id>: stores a signed, gzipped session in R2 without reading it, and
 * marks it pending for the hourly check.
 */
export const receiveSession: Handler = async (request, env, context, [id = ""]) => {
  const bytes = await readBytes(request, MAX_UPLOAD_BYTES);
  if (bytes instanceof Response) {
    return bytes;
  }
  const deviceKey = request.headers.get(DEVICE_HEADER) ?? "";
  const device = await env.DB.prepare("SELECT public_key FROM devices WHERE device_key = ?")
    .bind(deviceKey)
    .first<{ public_key: string }>();
  if (device === null) {
    return apiError(
      "unknown_device",
      `No device is registered under the ${DEVICE_HEADER} header.`,
      STATUS.unauthorized,
    );
  }
  const signature = request.headers.get(SIGNATURE_HEADER) ?? "";
  if (!(await verifySignature(device.public_key, signature, bytes))) {
    return apiError(
      "bad_signature",
      "The body isn't signed by this device's registered key.",
      STATUS.unauthorized,
    );
  }
  const now = context.now();
  const existing = await storedAnswer(env.DB, id, deviceKey);
  if (existing !== null) {
    if (!existing.ownPending || !(await fileMissing(env, id, now))) {
      return existing.response;
    }
    // The first upload stopped after claiming the id and before storing the file.
    await forget(env, id);
  }
  // Claims the id and checks the daily limit in one statement, so neither can race.
  const claimed = await env.DB.prepare(
    `INSERT INTO sessions (id, device_key, submitted_at, status, raw_bytes)
     SELECT ?1, ?2, ?3, 'pending', ?4
     WHERE (SELECT COUNT(*) FROM sessions WHERE device_key = ?2 AND submitted_at > ?5) < ?6
     ON CONFLICT (id) DO NOTHING`,
  )
    .bind(
      id,
      deviceKey,
      now.toISOString(),
      bytes.byteLength,
      new Date(now.getTime() - DAY_MS).toISOString(),
      SESSIONS_PER_DAY,
    )
    .run();
  if (claimed.meta.changes === 0) {
    return (
      (await storedAnswer(env.DB, id, deviceKey))?.response ??
      apiError(
        "daily_limit",
        `This device has sent ${String(SESSIONS_PER_DAY)} sessions in the last 24 hours.`,
        STATUS.tooMany,
      )
    );
  }
  // Anything failing from here on takes the row and its reservation back, so a retry
  // never finds a pending row with no file behind it.
  let reserved = false;
  try {
    reserved = await reserveBytes(env, bytes.byteLength);
    if (!reserved || !(await reserveOperation(env, "class-a", now))) {
      await forget(env, id);
      if (reserved) {
        await releaseBytes(env, bytes.byteLength);
      }
      await countFailure(env.DB, "upload_refused", now);
      return overBudget();
    }
    await env.SESSIONS.put(rawKey(id), bytes, {
      httpMetadata: { contentType: "application/gzip" },
    });
  } catch (error) {
    await forget(env, id);
    if (reserved) {
      await releaseBytes(env, bytes.byteLength);
    }
    throw error;
  }
  return json({ id, status: "pending" }, STATUS.accepted);
};

/** GET /v1/sessions/<id>: a session's status, and the issues that refused it. */
export const sessionStatus: Handler = async (_request, env, _context, [id = ""]) => {
  const row = await env.DB.prepare("SELECT status, issues FROM sessions WHERE id = ?")
    .bind(id)
    .first<{ status: SessionStatus; issues: string | null }>();
  if (row === null) {
    return apiError("not_found", "There's no session with that id.", STATUS.notFound);
  }
  if (row.issues === null) {
    return json({ id, status: row.status });
  }
  const issues = z.array(issueSchema).parse(JSON.parse(row.issues));
  return json({ id, status: row.status, issues });
};
