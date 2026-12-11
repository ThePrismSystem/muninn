import {
  scoreRuns,
  sessionPairs,
  type GpuGroupId,
  type PairObservation,
  type SessionRecord,
} from "@muninn/shared";

import type { WorkerBundle } from "./bundle.js";

/** The spec holds a ratio more than 3 times, or under a third of, the median. */
const HOLD_FACTOR = 3;
const HOLD_LOG_RATIO = Math.log(HOLD_FACTOR);

export interface CheckedPair {
  readonly a: string;
  readonly b: string;
  readonly logRatio: number;
  /** The median of other devices' medians, or null while too few devices have one. */
  readonly medianLogRatio: number | null;
}

function median(values: readonly number[]): number {
  const sorted = [...values].sort((left, right) => left - right);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1
    ? (sorted[middle] ?? 0)
    : ((sorted[middle - 1] ?? 0) + (sorted[middle] ?? 0)) / 2;
}

interface RatioRow {
  readonly device_key: string;
  readonly log_ratio: number;
}

async function medianLogRatio(
  db: D1Database,
  submission: SessionRecord,
  gpuGroup: GpuGroupId,
  pair: { a: string; b: string },
  minDevices: number,
): Promise<number | null> {
  const { results } = await db
    .prepare(
      `SELECT pair_ratios.device_key, pair_ratios.log_ratio
       FROM pair_ratios
       JOIN sessions ON sessions.id = pair_ratios.session_id
       JOIN devices ON devices.device_key = pair_ratios.device_key
       WHERE pair_ratios.gpu_group = ? AND pair_ratios.console = ? AND pair_ratios.player = ?
         AND pair_ratios.game = ? AND pair_ratios.a = ? AND pair_ratios.b = ?
         AND pair_ratios.device_key != ? AND sessions.status = 'accepted' AND devices.hidden = 0`,
    )
    .bind(
      gpuGroup,
      submission.console,
      submission.player,
      submission.game,
      pair.a,
      pair.b,
      submission.deviceKey,
    )
    .all<RatioRow>();
  const byDevice = new Map<string, number[]>();
  for (const row of results) {
    byDevice.set(row.device_key, [...(byDevice.get(row.device_key) ?? []), row.log_ratio]);
  }
  return byDevice.size < minDevices ? null : median([...byDevice.values()].map(median));
}

/**
 * Compares each driver pair in the session with the median of the other visible devices'
 * accepted ratios for the same GPU group, console, player and game, with one vote per
 * device. Holds the session when any pair is more than 3 times off its median.
 */
export async function holdCheck(
  db: D1Database,
  submission: SessionRecord,
  gpuGroup: GpuGroupId,
  bundle: WorkerBundle,
): Promise<{ hold: boolean; pairs: CheckedPair[] }> {
  const pairs = await Promise.all(
    sessionPairs(scoreRuns(submission, bundle.runScoreWeights)).map(async (pair) => ({
      ...pair,
      medianLogRatio: await medianLogRatio(db, submission, gpuGroup, pair, bundle.minDevices),
    })),
  );
  const hold = pairs.some(
    (pair) =>
      pair.medianLogRatio !== null &&
      Math.abs(pair.logRatio - pair.medianLogRatio) > HOLD_LOG_RATIO,
  );
  return { hold, pairs };
}

/** The pair_ratios rows an accepted session adds, for the hold check's medians. */
export function pairRatioInserts(
  db: D1Database,
  sessionId: string,
  submission: SessionRecord,
  gpuGroup: GpuGroupId,
  pairs: readonly PairObservation[],
): D1PreparedStatement[] {
  return pairs.map((pair) =>
    db
      .prepare(
        `INSERT INTO pair_ratios (session_id, device_key, gpu_group, console, player, game, a, b, log_ratio)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(
        sessionId,
        submission.deviceKey,
        gpuGroup,
        submission.console,
        submission.player,
        submission.game,
        pair.a,
        pair.b,
        pair.logRatio,
      ),
  );
}
