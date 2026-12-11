import {
  driverId,
  type GlitchAnswer,
  type MeasuredRun,
  type SessionRecord,
  type Submission,
} from "../runs/schema.js";

import { recordedMetrics } from "./metrics.js";

const SECONDS_PER_MINUTE = 60;

export interface RunScoreWeights {
  readonly average: number;
  readonly onePercentLow: number;
}

/**
 * Divides the average and the 1% low by the target and caps each at 1, since running
 * faster than full speed doesn't help, then combines them with a weighted harmonic
 * mean so bad lows pull the score down. With no 1% low, the capped average alone.
 */
export function runScore(
  averageFps: number,
  onePercentLowFps: number | null,
  targetFps: number,
  weights: RunScoreWeights,
): number {
  const average = Math.min(averageFps / targetFps, 1);
  if (onePercentLowFps === null) {
    return average;
  }
  const low = Math.min(onePercentLowFps / targetFps, 1);
  if (average === 0 || low === 0) {
    return 0;
  }
  return (
    (weights.average + weights.onePercentLow) /
    (weights.average / average + weights.onePercentLow / low)
  );
}

export interface ScoredRun {
  readonly driver: string;
  readonly glitches: GlitchAnswer;
  readonly averageFps: number | null;
  readonly onePercentLowFps: number | null;
  /** Recorded runs only. */
  readonly stuttersPerMinute: number | null;
  /** Null when the run crashed, couldn't be measured, or scored 0. */
  readonly score: number | null;
}

function usableScore(glitches: GlitchAnswer, score: number): number | null {
  return glitches === "crashed" || score === 0 ? null : score;
}

/** Each run's metrics, from its frame times or as typed. Frame times aren't kept. */
export function measureRuns(submission: Submission): MeasuredRun[] {
  if (submission.entry === "typed") {
    return submission.runs.map((run) => ({ ...run, stuttersPerMinute: null }));
  }
  return submission.runs.map(({ frameTimesNs, ...run }) => {
    const metrics = recordedMetrics(frameTimesNs, submission.targetFps);
    return metrics === null
      ? { ...run, averageFps: null, onePercentLowFps: null, stuttersPerMinute: null }
      : {
          ...run,
          averageFps: metrics.averageFps,
          onePercentLowFps: metrics.onePercentLowFps,
          stuttersPerMinute: (metrics.stutters / metrics.durationS) * SECONDS_PER_MINUTE,
        };
  });
}

/** The record stored for a checked submission. */
export function toRecord(submission: Submission): SessionRecord {
  return { ...submission, runs: measureRuns(submission) };
}

/** The parts of a stored session that its scores come from. */
export type ScoringInput = Pick<SessionRecord, "entry" | "runs" | "targetFps">;

/**
 * Scores each run of a session. In a typed session where any run lacks a 1% low, every
 * run is scored on its average alone, so all its runs compare alike. A run that couldn't
 * be measured scores null.
 */
export function scoreRuns(session: ScoringInput, weights: RunScoreWeights): ScoredRun[] {
  const averageOnly =
    session.entry === "typed" && session.runs.some((run) => run.onePercentLowFps === null);
  return session.runs.map((run) => ({
    driver: driverId(run.driver),
    glitches: run.glitches,
    averageFps: run.averageFps,
    onePercentLowFps: run.onePercentLowFps,
    stuttersPerMinute: run.stuttersPerMinute,
    score:
      run.averageFps === null
        ? null
        : usableScore(
            run.glitches,
            runScore(
              run.averageFps,
              averageOnly ? null : run.onePercentLowFps,
              session.targetFps,
              weights,
            ),
          ),
  }));
}
