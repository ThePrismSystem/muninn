import {
  scoreRuns,
  sessionPairs,
  sessionRecordSchema,
  type GpuGroupId,
  type SessionRecord,
} from "@muninn/shared";

import { lookup } from "./bundle.js";
import { holdCheck, pairRatioInserts } from "./hold.js";
import { apiError, json, STATUS, unauthorized } from "./http.js";

import type { Context, Handler } from "./app.js";

interface SessionRow {
  readonly id: string;
  readonly device_key: string;
  readonly submitted_at: string;
  readonly body: string;
}

function notFound(what: string): Response {
  return apiError("not_found", `There's no ${what} with that id.`, STATUS.notFound);
}

/** The stored record and its GPU group. Stored records passed these checks when they came in. */
function storedSession(
  row: SessionRow,
  context: Context,
): { submission: SessionRecord; gpuGroup: GpuGroupId } {
  const submission = sessionRecordSchema.parse(JSON.parse(row.body));
  const gpuGroup = lookup(context.bundle.thorModels, submission.thorModel);
  if (gpuGroup === undefined) {
    throw new Error(`Session ${row.id} names a Thor model the catalog no longer has`);
  }
  return { submission, gpuGroup };
}

/** Wraps a handler so it runs only with the admin token. */
function adminOnly(handler: Handler): Handler {
  return (request, env, context, params) => {
    const denied = unauthorized(request, env.ADMIN_TOKEN);
    return denied === null ? handler(request, env, context, params) : Promise.resolve(denied);
  };
}

/** GET /v1/admin/held: each held session, with every pair next to the median that held it. */
export const listHeld: Handler = adminOnly(async (_request, env, context) => {
  const { results } = await env.DB.prepare(
    `SELECT sessions.id, sessions.device_key, sessions.submitted_at, sessions.body, devices.pseudonym
     FROM sessions JOIN devices ON devices.device_key = sessions.device_key
     WHERE sessions.status = 'held' ORDER BY sessions.submitted_at, sessions.id`,
  ).all<SessionRow & { pseudonym: string }>();
  const held = await Promise.all(
    results.map(async (row) => {
      const { submission, gpuGroup } = storedSession(row, context);
      const { pairs } = await holdCheck(env.DB, submission, gpuGroup, context.bundle);
      return {
        id: row.id,
        device: row.pseudonym,
        submittedAt: row.submitted_at,
        console: submission.console,
        player: submission.player,
        game: submission.game,
        pairs,
      };
    }),
  );
  return json(held);
});

async function sessionRow(db: D1Database, id: string): Promise<SessionRow | null> {
  return db
    .prepare("SELECT id, device_key, submitted_at, body FROM sessions WHERE id = ?")
    .bind(id)
    .first<SessionRow>();
}

/** POST /v1/admin/sessions/<id>/approve: accepts a held or hidden session. */
export const approveSession: Handler = adminOnly(async (_request, env, context, [id = ""]) => {
  const row = await sessionRow(env.DB, id);
  if (row === null) {
    return notFound("session");
  }
  const { submission, gpuGroup } = storedSession(row, context);
  const pairs = sessionPairs(scoreRuns(submission, context.bundle.runScoreWeights));
  await env.DB.batch([
    env.DB.prepare("UPDATE sessions SET status = 'accepted' WHERE id = ?").bind(id),
    env.DB.prepare("DELETE FROM pair_ratios WHERE session_id = ?").bind(id),
    ...pairRatioInserts(env.DB, id, submission, gpuGroup, pairs),
  ]);
  return json({ id, status: "accepted" });
});

/** POST /v1/admin/sessions/<id>/hide: leaves a session out of scoring and the dataset. */
export const hideSession: Handler = adminOnly(async (_request, env, _context, [id = ""]) => {
  if ((await sessionRow(env.DB, id)) === null) {
    return notFound("session");
  }
  await env.DB.batch([
    env.DB.prepare("UPDATE sessions SET status = 'hidden' WHERE id = ?").bind(id),
    env.DB.prepare("DELETE FROM pair_ratios WHERE session_id = ?").bind(id),
  ]);
  return json({ id, status: "hidden" });
});

function setDeviceHidden(hidden: boolean): Handler {
  return adminOnly(async (_request, env, _context, [pseudonym = ""]) => {
    const result = await env.DB.prepare("UPDATE devices SET hidden = ? WHERE pseudonym = ?")
      .bind(hidden ? 1 : 0, pseudonym)
      .run();
    return result.meta.changes === 0 ? notFound("device") : json({ device: pseudonym, hidden });
  });
}

/** POST /v1/admin/devices/<pseudonym>/hide and /show. */
export const hideDevice = setDeviceHidden(true);
export const showDevice = setDeviceHidden(false);
