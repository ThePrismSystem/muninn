import { readFileSync } from "node:fs";

import { describe, expect, it } from "vitest";

import { recordedMetrics } from "./metrics.js";

const MS = 1_000_000;

function timesFrom(intervalsNs: readonly number[]): number[] {
  const times = [0];
  for (const interval of intervalsNs) {
    times.push((times.at(-1) ?? 0) + interval);
  }
  return times;
}

describe("recordedMetrics", () => {
  it("steadyCaptureHasNoStutters", () => {
    const metrics = recordedMetrics(timesFrom(Array<number>(3600).fill(16_666_667)), 60);
    expect(metrics?.averageFps).toBeCloseTo(60, 2);
    expect(metrics?.onePercentLowFps).toBeCloseTo(60, 2);
    expect(metrics?.stutters).toBe(0);
    expect(metrics?.durationS).toBeCloseTo(60, 2);
  });

  it("weightsTheOnePercentLowByTime", () => {
    const intervals = [...Array<number>(990).fill(10 * MS), 100 * MS];
    const metrics = recordedMetrics(timesFrom(intervals), 60);
    expect(metrics?.durationS).toBe(10);
    expect(metrics?.averageFps).toBeCloseTo(99.1, 6);
    // Counting frames instead of time would give the mean of the ten slowest: 19.
    expect(metrics?.onePercentLowFps).toBeCloseTo(10, 6);
    expect(metrics?.stutters).toBe(1);
  });

  it("dropsRepeatedTimestamps", () => {
    expect(recordedMetrics([0, 10 * MS, 10 * MS, 20 * MS], 60)?.averageFps).toBe(100);
  });

  it("skips a time that goes backwards and measures the next frame from it", () => {
    const metrics = recordedMetrics([0, 10 * MS, 5 * MS, 20 * MS], 60);
    expect(metrics?.durationS).toBeCloseTo(0.025, 12);
    expect(metrics?.averageFps).toBeCloseTo(80, 9);
  });

  it("returnsNullForTooFewFrames", () => {
    expect(recordedMetrics([], 60)).toBeNull();
    expect(recordedMetrics([5], 60)).toBeNull();
    expect(recordedMetrics([5, 5], 60)).toBeNull();
  });

  it("matches the fixture the app checks too", () => {
    const fixture = JSON.parse(
      readFileSync(new URL("../../fixtures/recorded-metrics.json", import.meta.url), "utf8"),
    ) as { targetFps: number; frameTimesNs: number[]; metrics: unknown };
    expect(recordedMetrics(fixture.frameTimesNs, fixture.targetFps)).toEqual(fixture.metrics);
  });
});
