import { OTHER_PLAYER, intakeResultSchema } from "@muninn/shared";

import { releaseSessionBytes, reserveOperation } from "./budget.js";
import { recentFailures } from "./failures.js";
import { apiError, json, parseBody, readBody, STATUS, unauthorized } from "./http.js";
import { noPlayerYet, overBudget, rawKey } from "./sessions.js";

import type { Env, Handler } from "./app.js";

const PAGE_SIZE = 50;
/** A session is listed only once its upload has long finished, so the hourly check never
 *  reads a row whose file is still on its way into R2. */
const SETTLE_MS = 300_000;
/** A record is a few kilobytes and a refusal at most 20 short issues. */
const MAX_RESULT_BYTES = 65_536;

/** Wraps a handler so it runs only with the intake token. */
function intakeOnly(handler: Handler): Handler {
  return (request, env, context, params) => {
    const denied = unauthorized(request, env.INTAKE_TOKEN);
    return denied === null ? handler(request, env, context, params) : Promise.resolve(denied);
  };
}

/** Refused sessions whose file a failed delete left behind, freed at the start of a check. */
const SWEEP_SIZE = 20;

/** Deletes a refused session's file and gives its bytes back. Both are safe to repeat. */
async function freeRefused(env: Env, id: string): Promise<void> {
  await env.SESSIONS.delete(rawKey(id));
  await releaseSessionBytes(env, id);
}

/**
 * GET /v1/intake/pending?after=<id>: one page of settled pending sessions, by id. The first
 * page of a check also frees the refused sessions whose file couldn't be deleted.
 */
export const listPending: Handler = intakeOnly(async (request, env, context) => {
  const after = new URL(request.url).searchParams.get("after") ?? "";
  if (after === "") {
    const { results: leftover } = await env.DB.prepare(
      "SELECT id FROM sessions WHERE status = 'refused' AND raw_bytes > 0 LIMIT ?",
    )
      .bind(SWEEP_SIZE)
      .all<{ id: string }>();
    for (const { id } of leftover) {
      await freeRefused(env, id);
    }
  }
  const settled = new Date(context.now().getTime() - SETTLE_MS).toISOString();
  const { results } = await env.DB.prepare(
    `SELECT id, device_key, submitted_at FROM sessions
     WHERE status = 'pending' AND submitted_at <= ? AND id > ?
     ORDER BY id LIMIT ?`,
  )
    .bind(settled, after, PAGE_SIZE + 1)
    .all<{ id: string; device_key: string; submitted_at: string }>();
  const page = results.slice(0, PAGE_SIZE);
  return json({
    sessions: page.map((row) => ({
      id: row.id,
      deviceKey: row.device_key,
      submittedAt: row.submitted_at,
    })),
    next: results.length > PAGE_SIZE ? (page.at(-1)?.id ?? null) : null,
  });
});

/** GET /v1/intake/failures: the Worker's errors and refused uploads on each recent day. */
export const listFailures: Handler = intakeOnly(async (_request, env, context) =>
  json(await recentFailures(env.DB, context.now())),
);

/** GET /v1/intake/sessions/<id>/raw: the stored gzip bytes, within the read budget. */
export const rawSession: Handler = intakeOnly(async (_request, env, context, [id = ""]) => {
  if (!(await reserveOperation(env, "class-b", context.now()))) {
    return overBudget();
  }
  const object = await env.SESSIONS.get(rawKey(id));
  if (object === null) {
    return apiError("not_found", "There's no file for that session.", STATUS.notFound);
  }
  return new Response(object.body, { headers: { "Content-Type": "application/gzip" } });
});

function notPending(): Response {
  return apiError("conflict", "The session isn't pending any more.", STATUS.conflict);
}

/**
 * POST /v1/intake/sessions/<id>: records what the hourly check found. A refusal updates
 * the row first, then deletes the file and frees its bytes, so a lost race changes
 * nothing. Besides pending sessions it takes a held request whose app has joined the
 * catalog, which becomes its player's session.
 */
export const reportResult: Handler = intakeOnly(async (request, env, _context, [id = ""]) => {
  const body = await readBody(request, MAX_RESULT_BYTES);
  if (body instanceof Response) {
    return body;
  }
  const result = parseBody(body.text, intakeResultSchema);
  if (result instanceof Response) {
    return result;
  }
  const row = await env.DB.prepare(
    `SELECT device_key, status, json_extract(record, '$.player') AS player
     FROM sessions WHERE id = ?`,
  )
    .bind(id)
    .first<{ device_key: string; status: string; player: string | null }>();
  if (row === null) {
    return apiError("not_found", "There's no session with that id.", STATUS.notFound);
  }
  if (row.status === "refused" && result.status === "refused") {
    // A retry after the file's delete failed: finish what the first report started.
    await freeRefused(env, id);
    return json({ id, status: "refused" });
  }
  const waitsForPlayer = row.status === "held" && row.player === OTHER_PLAYER;
  if (row.status !== "pending" && !(waitsForPlayer && result.status !== "refused")) {
    return notPending();
  }
  if (result.status === "refused") {
    const updated = await env.DB.prepare(
      "UPDATE sessions SET status = 'refused', issues = ? WHERE id = ? AND status = 'pending'",
    )
      .bind(JSON.stringify(result.issues), id)
      .run();
    if (updated.meta.changes === 0) {
      return notPending();
    }
    await freeRefused(env, id);
    return json({ id, status: "refused" });
  }
  const { record } = result;
  if (record.id !== id || record.deviceKey !== row.device_key) {
    return apiError("invalid_body", "The record isn't this session's.", STATUS.badRequest, [
      { path: "record", message: "must have this session's id and device" },
    ]);
  }
  if (record.player === OTHER_PLAYER && (waitsForPlayer || result.status === "accepted")) {
    return noPlayerYet();
  }
  const updated = await env.DB.prepare(
    `UPDATE sessions SET status = ?, record = ?, hold_pairs = ?
     WHERE id = ? AND (status = 'pending'
       OR (status = 'held' AND json_extract(record, '$.player') = ?))`,
  )
    .bind(
      result.status,
      JSON.stringify(record),
      result.status === "held" ? JSON.stringify(result.pairs) : null,
      id,
      OTHER_PLAYER,
    )
    .run();
  return updated.meta.changes === 0 ? notPending() : json({ id, status: result.status });
});
