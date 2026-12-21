import {
  OTHER_PLAYER,
  heldPairSchema,
  sessionRecordSchema,
  type SessionStatus,
} from "@muninn/shared";
import { z } from "zod";

import { apiError, json, STATUS, unauthorized } from "./http.js";
import { noPlayerYet } from "./sessions.js";

import type { Handler } from "./app.js";

interface SessionRow {
  readonly id: string;
  readonly status: SessionStatus;
  readonly record: string | null;
  readonly issues: string | null;
  /** The player its record names. */
  readonly player: string | null;
}

function notFound(what: string): Response {
  return apiError("not_found", `There's no ${what} with that id.`, STATUS.notFound);
}

/** Wraps a handler so it runs only with the admin token. */
function adminOnly(handler: Handler): Handler {
  return (request, env, context, params) => {
    const denied = unauthorized(request, env.ADMIN_TOKEN);
    return denied === null ? handler(request, env, context, params) : Promise.resolve(denied);
  };
}

const heldPairsSchema = z.array(heldPairSchema);

/** GET /v1/admin/held: each held session, with every pair next to the median that held it. */
export const listHeld: Handler = adminOnly(async (_request, env) => {
  const { results } = await env.DB.prepare(
    `SELECT sessions.id, sessions.submitted_at, sessions.record, sessions.hold_pairs,
            devices.pseudonym
     FROM sessions JOIN devices ON devices.device_key = sessions.device_key
     WHERE sessions.status = 'held' AND sessions.record IS NOT NULL
     ORDER BY sessions.submitted_at, sessions.id`,
  ).all<{
    id: string;
    submitted_at: string;
    record: string;
    hold_pairs: string | null;
    pseudonym: string;
  }>();
  return json(
    results.map((row) => {
      const record = sessionRecordSchema.parse(JSON.parse(row.record));
      return {
        id: row.id,
        device: row.pseudonym,
        submittedAt: row.submitted_at,
        console: record.console,
        player: record.player,
        app: record.app ?? null,
        game: record.game,
        pairs: heldPairsSchema.parse(JSON.parse(row.hold_pairs ?? "[]")),
      };
    }),
  );
});

async function sessionRow(db: D1Database, id: string): Promise<SessionRow | null> {
  return db
    .prepare(
      `SELECT id, status, record, issues, json_extract(record, '$.player') AS player
       FROM sessions WHERE id = ?`,
    )
    .bind(id)
    .first<SessionRow>();
}

/** What approving a session makes of it, or null when it can't be approved. */
function approvedStatus(row: SessionRow): SessionStatus | null {
  if (row.record !== null && (row.status === "held" || row.status === "hidden")) {
    return row.player === OTHER_PLAYER ? "held" : "accepted";
  }
  return row.status === "hidden" && row.issues === null ? "pending" : null;
}

/**
 * POST /v1/admin/sessions/<id>/approve: a held session, or a hidden one with a record,
 * becomes accepted. One hidden before the hourly check reached it goes back to pending,
 * so the check runs on it. One refused before it was hidden stays as it is: its file is
 * gone. A session in an app the catalog lacks goes no further than held.
 */
export const approveSession: Handler = adminOnly(async (_request, env, _context, [id = ""]) => {
  const row = await sessionRow(env.DB, id);
  if (row === null) {
    return notFound("session");
  }
  const next = approvedStatus(row);
  if (next === null) {
    return apiError("conflict", `A ${row.status} session can't be approved.`, STATUS.conflict);
  }
  if (next === row.status) {
    return noPlayerYet();
  }
  await env.DB.prepare("UPDATE sessions SET status = ? WHERE id = ?").bind(next, id).run();
  return json({ id, status: next });
});

/** POST /v1/admin/sessions/<id>/hide: leaves a session out of scoring and the dataset. */
export const hideSession: Handler = adminOnly(async (_request, env, _context, [id = ""]) => {
  if ((await sessionRow(env.DB, id)) === null) {
    return notFound("session");
  }
  await env.DB.prepare("UPDATE sessions SET status = 'hidden' WHERE id = ?").bind(id).run();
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
