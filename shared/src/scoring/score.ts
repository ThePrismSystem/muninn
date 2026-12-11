import {
  driverId,
  type GlitchAnswer,
  type RecordedSession,
  type TypedSession,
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

/**
 * Measures and scores each run of a session. In a typed session where any run lacks a
 * 1% low, every run is scored on its average alone, so all its runs compare alike.
 */
/** The parts of a session, stored or submitted, that its scores come from. */
export type ScoringInput =
  | Pick<RecordedSession, "entry" | "runs" | "targetFps">
  | Pick<TypedSession, "entry" | "runs" | "targetFps">;

export function scoreRuns(session: ScoringInput, weights: RunScoreWeights): ScoredRun[] {
  if (session.entry === "typed") {
    const averageOnly = session.runs.some((run) => run.onePercentLowFps === null);
    return session.runs.map((run) => ({
      driver: driverId(run.driver),
      glitches: run.glitches,
      averageFps: run.averageFps,
      onePercentLowFps: run.onePercentLowFps,
      stuttersPerMinute: null,
      score: usableScore(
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
  return session.runs.map((run) => {
    const metrics = recordedMetrics(run.frameTimesNs, session.targetFps);
    if (metrics === null) {
      return {
        driver: driverId(run.driver),
        glitches: run.glitches,
        averageFps: null,
        onePercentLowFps: null,
        stuttersPerMinute: null,
        score: null,
      };
    }
    return {
      driver: driverId(run.driver),
      glitches: run.glitches,
      averageFps: metrics.averageFps,
      onePercentLowFps: metrics.onePercentLowFps,
      stuttersPerMinute: (metrics.stutters / metrics.durationS) * SECONDS_PER_MINUTE,
      score: usableScore(
        run.glitches,
        runScore(metrics.averageFps, metrics.onePercentLowFps, session.targetFps, weights),
      ),
    };
  });
}
