import { deviceKey } from "@muninn/shared";

import { json, unauthorized } from "./http.js";

import type { Handler } from "./app.js";

/** Sessions per export page. A record is a few kilobytes, so a page stays well under 1 MB. */
const PAGE_SIZE = 200;

interface StoredRow {
  readonly id: string;
  readonly submitted_at: string;
  readonly status: string;
  readonly record: string;
}

/** How a stored record starts: a JSON object with a first field to splice in front of. */
const RECORD_START = /^\s*\{\s*"/;

/**
 * A stored session as JSON text: its record with submittedAt and status spliced in. A
 * record of any other shape would splice into broken JSON, so it fails the page instead.
 */
function sessionText(row: StoredRow): string {
  if (!RECORD_START.test(row.record)) {
    throw new Error(`Session ${row.id}'s record isn't a JSON object with fields.`);
  }
  const fields = `"submittedAt":${JSON.stringify(row.submitted_at)},"status":${JSON.stringify(row.status)},`;
  return `{${fields}${row.record.trimStart().slice(1)}`;
}

/**
 * GET /v1/export/sessions?after=<id>: one page of the checked sessions (accepted, held
 * and hidden ones with a record), never parsed.
 */
export const exportSessions: Handler = async (request, env) => {
  const denied = unauthorized(request, env.EXPORT_TOKEN);
  if (denied !== null) {
    return denied;
  }
  const after = new URL(request.url).searchParams.get("after") ?? "";
  const { results } = await env.DB.prepare(
    `SELECT id, submitted_at, status, record FROM sessions
     WHERE id > ? AND status IN ('accepted', 'held', 'hidden') AND record IS NOT NULL
     ORDER BY id LIMIT ?`,
  )
    .bind(after, PAGE_SIZE + 1)
    .all<StoredRow>();
  const page = results.slice(0, PAGE_SIZE);
  const next = results.length > PAGE_SIZE ? (page.at(-1)?.id ?? null) : null;
  return new Response(
    `{"sessions":[${page.map(sessionText).join(",")}],"next":${JSON.stringify(next)}}`,
    { headers: { "Content-Type": "application/json; charset=utf-8" } },
  );
};

/** GET /v1/export/hidden-devices: the keys of every hidden device. */
export const exportHiddenDevices: Handler = async (request, env) => {
  const denied = unauthorized(request, env.EXPORT_TOKEN);
  if (denied !== null) {
    return denied;
  }
  const { results } = await env.DB.prepare(
    "SELECT device_key FROM devices WHERE hidden = 1 ORDER BY device_key",
  ).all<{ device_key: string }>();
  return json({ hiddenDevices: results.map((row) => deviceKey.parse(row.device_key)) });
};
