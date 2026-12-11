import type { ScoredRun } from "./score.js";

export interface PairObservation {
  /** The driver that sorts first. */
  readonly a: string;
  readonly b: string;
  /** ln(score of a) − ln(score of b). */
  readonly logRatio: number;
}

/**
 * Compares every pair of scored drivers in one session. Runs without a score are left
 * out. A driver run twice uses the mean of its log scores.
 */
export function sessionPairs(runs: readonly ScoredRun[]): PairObservation[] {
  const logScores = new Map<string, number[]>();
  for (const run of runs) {
    if (run.score !== null) {
      logScores.set(run.driver, [...(logScores.get(run.driver) ?? []), Math.log(run.score)]);
    }
  }
  const drivers = [...logScores.entries()]
    .map(([driver, values]) => ({
      driver,
      logScore: values.reduce((sum, value) => sum + value, 0) / values.length,
    }))
    .sort((left, right) => (left.driver < right.driver ? -1 : 1));
  return drivers.flatMap((first, index) =>
    drivers.slice(index + 1).map((second) => ({
      a: first.driver,
      b: second.driver,
      logRatio: first.logScore - second.logScore,
    })),
  );
}
