import type { WorkerFailureKind, WorkerFailures } from "@muninn/shared";

/** Days of counts kept, today included. */
const KEEP_DAYS = 7;
const DAY_MS = 86_400_000;

function utcDay(date: Date): string {
  return date.toISOString().slice(0, "YYYY-MM-DD".length);
}

function firstKept(now: Date): string {
  return utcDay(new Date(now.getTime() - (KEEP_DAYS - 1) * DAY_MS));
}

/** Adds one to today's count of kind, and drops the days past the week kept. */
export async function countFailure(
  db: D1Database,
  kind: WorkerFailureKind,
  now: Date,
): Promise<void> {
  await db.batch([
    db.prepare("DELETE FROM failures WHERE day < ?").bind(firstKept(now)),
    db
      .prepare(
        `INSERT INTO failures (kind, day, count) VALUES (?, ?, 1)
         ON CONFLICT (kind, day) DO UPDATE SET count = count + 1`,
      )
      .bind(kind, utcDay(now)),
  ]);
}

/** The counts of the week kept, oldest day first. */
export async function recentFailures(db: D1Database, now: Date): Promise<WorkerFailures> {
  const { results } = await db
    .prepare("SELECT day, kind, count FROM failures WHERE day >= ? ORDER BY day, kind")
    .bind(firstKept(now))
    .all<WorkerFailures["days"][number]>();
  return { days: results };
}
