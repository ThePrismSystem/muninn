import type { Env } from "./app.js";

/** R2's free tier: storage in GB-months, and Class A (uploads) and Class B (reads)
 *  operations a month. Deletes are free. */
export const R2_FREE_TIER = {
  storageBytes: 10_000_000_000,
  classA: 1_000_000,
  classB: 10_000_000,
} as const;

type Operation = "class-a" | "class-b";
type BudgetEnv = Pick<Env, "DB" | "R2_BUDGET_PERCENT">;

/** Billing periods run a month at most, so no period can pass a 31-day window's limit. */
const WINDOW_DAYS = 31;
const DAY_MS = 86_400_000;
const PERCENT = 100;
const STORAGE = "storage";

/** The environment's share of the free tier, or 0, which refuses everything, when the
 *  setting isn't a whole number from 1 to 100. */
function limit(env: BudgetEnv, free: number): number {
  const share = Number(env.R2_BUDGET_PERCENT);
  const valid = env.R2_BUDGET_PERCENT !== "" && Number.isInteger(share) && share >= 1;
  return valid && share <= PERCENT ? Math.floor((free * share) / PERCENT) : 0;
}

function utcDay(date: Date): string {
  return date.toISOString().slice(0, "YYYY-MM-DD".length);
}

/**
 * Reserves one R2 operation before it's made. Succeeds while the last 31 days' count,
 * this one included, stays within the budget. One conditional statement, so concurrent
 * requests can't pass the limit together.
 */
export async function reserveOperation(
  env: BudgetEnv,
  kind: Operation,
  now: Date,
): Promise<boolean> {
  const max = limit(env, kind === "class-a" ? R2_FREE_TIER.classA : R2_FREE_TIER.classB);
  const today = utcDay(now);
  const since = utcDay(new Date(now.getTime() - (WINDOW_DAYS - 1) * DAY_MS));
  const [, , reserved] = await env.DB.batch([
    env.DB.prepare("DELETE FROM r2_budget WHERE kind = ? AND day < ?").bind(kind, since),
    env.DB.prepare(
      "INSERT INTO r2_budget (kind, day, used) VALUES (?, ?, 0) ON CONFLICT (kind, day) DO NOTHING",
    ).bind(kind, today),
    env.DB.prepare(
      `UPDATE r2_budget SET used = used + 1
       WHERE kind = ?1 AND day = ?2
         AND (SELECT SUM(used) FROM r2_budget WHERE kind = ?1 AND day >= ?3) + 1 <= ?4
       RETURNING used`,
    ).bind(kind, today, since, max),
  ]);
  return (reserved?.results.length ?? 0) > 0;
}

/** Reserves room for a file before it's stored. */
export async function reserveBytes(env: BudgetEnv, bytes: number): Promise<boolean> {
  const max = limit(env, R2_FREE_TIER.storageBytes);
  const [, reserved] = await env.DB.batch([
    env.DB.prepare(
      "INSERT INTO r2_budget (kind, day, used) VALUES (?, '', 0) ON CONFLICT (kind, day) DO NOTHING",
    ).bind(STORAGE),
    env.DB.prepare(
      `UPDATE r2_budget SET used = used + ?2
       WHERE kind = ?1 AND day = '' AND used + ?2 <= ?3
       RETURNING used`,
    ).bind(STORAGE, bytes, max),
  ]);
  return (reserved?.results.length ?? 0) > 0;
}

/** Gives back the room a deleted or never-stored file held, never going below 0. */
export async function releaseBytes(env: BudgetEnv, bytes: number): Promise<void> {
  await env.DB.prepare("UPDATE r2_budget SET used = MAX(used - ?, 0) WHERE kind = ? AND day = ''")
    .bind(bytes, STORAGE)
    .run();
}

/**
 * Gives back a stored session's bytes once: the same batch sets its row's raw_bytes to 0,
 * so a retry, or the sweep after a failed delete, frees nothing twice.
 */
export async function releaseSessionBytes(env: BudgetEnv, id: string): Promise<void> {
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE r2_budget SET used = MAX(used - (SELECT raw_bytes FROM sessions WHERE id = ?2), 0)
       WHERE kind = ?1 AND day = ''`,
    ).bind(STORAGE, id),
    env.DB.prepare("UPDATE sessions SET raw_bytes = 0 WHERE id = ?").bind(id),
  ]);
}
