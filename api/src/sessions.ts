import { submissionSchema, toRecord, type SessionStatus } from "@muninn/shared";

import { lookup } from "./bundle.js";
import { verifySignature } from "./crypto.js";
import { holdCheck, pairRatioInserts } from "./hold.js";
import {
  apiError,
  json,
  parseBody,
  readBody,
  SIGNATURE_HEADER,
  staleSignature,
  STATUS,
} from "./http.js";
import { sessionIssues } from "./rules.js";

import type { Handler } from "./app.js";

/** The header naming the submitting device by its device key. */
const DEVICE_HEADER = "Muninn-Device";
/** Sessions one device may submit in a day. */
const SESSIONS_PER_DAY = 20;
const DAY_MS = 86_400_000;

/** The answer for a session id already stored: its status for its own device, else 409. */
async function storedAnswer(
  db: D1Database,
  id: string,
  deviceKey: string,
): Promise<Response | null> {
  const stored = await db
    .prepare("SELECT device_key, status FROM sessions WHERE id = ?")
    .bind(id)
    .first<{ device_key: string; status: SessionStatus }>();
  if (stored === null) {
    return null;
  }
  return stored.device_key === deviceKey
    ? json({ id, status: stored.status })
    : apiError("conflict", "Another device already sent a session with this id.", STATUS.conflict);
}

/** POST /v1/sessions: checks a signed session and stores it as accepted or held. */
export const submitSession: Handler = async (request, env, context) => {
  const body = await readBody(request);
  if (body instanceof Response) {
    return body;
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
  if (!(await verifySignature(device.public_key, signature, body.bytes))) {
    return apiError(
      "bad_signature",
      "The body isn't signed by this device's registered key.",
      STATUS.unauthorized,
    );
  }
  const submission = parseBody(body.text, submissionSchema);
  if (submission instanceof Response) {
    return submission;
  }
  if (submission.deviceKey !== deviceKey) {
    return apiError(
      "invalid_body",
      `deviceKey doesn't match the ${DEVICE_HEADER} header.`,
      STATUS.badRequest,
      [{ path: "deviceKey", message: `doesn't match the ${DEVICE_HEADER} header` }],
    );
  }
  const stored = await storedAnswer(env.DB, submission.id, deviceKey);
  if (stored !== null) {
    return stored;
  }
  const now = context.now();
  const stale = staleSignature(submission.signedAt, now);
  if (stale !== null) {
    return stale;
  }
  const issues = sessionIssues(submission, context.bundle);
  if (issues.length > 0) {
    return apiError(
      "invalid_session",
      `The session breaks ${String(issues.length)} of the API's rules.`,
      STATUS.unprocessable,
      issues,
    );
  }
  const recent = await env.DB.prepare(
    "SELECT COUNT(*) AS count FROM sessions WHERE device_key = ? AND submitted_at > ?",
  )
    .bind(deviceKey, new Date(now.getTime() - DAY_MS).toISOString())
    .first<{ count: number }>();
  if ((recent?.count ?? 0) >= SESSIONS_PER_DAY) {
    return apiError(
      "daily_limit",
      `This device has sent ${String(SESSIONS_PER_DAY)} sessions in the last 24 hours.`,
      STATUS.tooMany,
    );
  }
  const gpuGroup = lookup(context.bundle.thorModels, submission.thorModel);
  if (gpuGroup === undefined) {
    throw new Error("sessionIssues let an unknown Thor model through");
  }
  // Frame times stay out of D1: the stored record keeps each run's metrics.
  const record = toRecord(submission);
  const { hold, pairs } = await holdCheck(env.DB, record, gpuGroup, context.bundle);
  const status: SessionStatus = hold ? "held" : "accepted";
  try {
    await env.DB.batch([
      env.DB.prepare(
        "INSERT INTO sessions (id, device_key, submitted_at, status, body) VALUES (?, ?, ?, ?, ?)",
      ).bind(submission.id, deviceKey, now.toISOString(), status, JSON.stringify(record)),
      ...(hold ? [] : pairRatioInserts(env.DB, submission.id, record, gpuGroup, pairs)),
    ]);
  } catch (error) {
    // A copy sent at the same moment won the insert: answer this one as its retry.
    const raced = await storedAnswer(env.DB, submission.id, deviceKey);
    if (raced === null) {
      throw error;
    }
    return raced;
  }
  return json({ id: submission.id, status }, STATUS.created);
};
