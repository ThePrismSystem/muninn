import { fileURLToPath } from "node:url";

import { describe, expect, test } from "vitest";

import { deviceKey } from "../fields.js";

import { MIN_RUN_SCORE, runScore, scoreRuns, toRecord } from "./score.js";

import type { Submission } from "../runs/schema.js";

const HALF = { average: 0.5, onePercentLow: 0.5 };
const FRAME_NS = 16_666_667;

describe("runScore", () => {
  test("gives the scores the app's port in SessionSummary.kt reads from the golden file", async () => {
    const weights = [HALF, { average: 0.7, onePercentLow: 0.3 }];
    const cases = [60, 45, 30, 27.8, 120, 0.12, 0, 1e-310].flatMap((averageFps) =>
      [null, 65, 30, 20.1, 0, 1e-310].flatMap((onePercentLowFps) =>
        [60, 30].flatMap((targetFps) =>
          weights.map((weight) => ({
            averageFps,
            onePercentLowFps,
            targetFps,
            weights: weight,
            score: runScore(averageFps, onePercentLowFps, targetFps, weight),
          })),
        ),
      ),
    );
    const file = fileURLToPath(new URL("../../fixtures/golden/run-score.json", import.meta.url));
    await expect(`${JSON.stringify(cases, null, 2)}\n`).toMatchFileSnapshot(file);
  });

  test("combines the two parts with a weighted harmonic mean", () => {
    expect(runScore(60, 30, 60, HALF)).toBeCloseTo(2 / 3, 4);
  });

  test("caps each part at full speed", () => {
    expect(runScore(120, 120, 60, HALF)).toBe(1);
  });

  test("uses the average alone without a 1% low", () => {
    expect(runScore(45, null, 60, HALF)).toBe(0.75);
  });

  test("never scores a running run below MIN_RUN_SCORE, so ratios stay finite", () => {
    expect(runScore(1e-310, null, 60, HALF)).toBe(MIN_RUN_SCORE);
    expect(runScore(1e-310, 1e-310, 60, HALF)).toBeCloseTo(MIN_RUN_SCORE, 12);
    expect(runScore(60, 1e-310, 60, HALF)).toBeCloseTo(2 / 1001, 12);
    expect(runScore(0.12, null, 60, HALF)).toBeCloseTo(0.002, 12);
  });

  test("is 0 when either part is 0", () => {
    expect(runScore(60, 0, 60, HALF)).toBe(0);
    expect(runScore(0, null, 60, HALF)).toBe(0);
  });
});

const sessionBase = {
  id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11",
  deviceKey: deviceKey.parse("a".repeat(64)),
  signedAt: "2026-12-01T09:59:58Z",
  thorModel: "thor-pro",
  gpu: "Adreno (TM) 740",
  androidBuild: "AYN-Thor-13-20240101",
  console: "switch",
  player: "eden-duo",
  playerVersion: "1.4.1",
  renderer: "vulkan",
  game: "alpha-quest",
  targetFps: 60,
  performanceMode: "performance",
  fanSetting: "auto",
} as const;
const runBase = { order: 0, startTempC: 38, endTempC: 40 } as const;
const steady = Array.from({ length: 3601 }, (_, index) => index * FRAME_NS);

describe("scoreRuns", () => {
  test("scores recorded runs and leaves crashed and unmeasurable ones out", () => {
    const session: Submission = {
      ...sessionBase,
      entry: "recorded",
      runs: [
        {
          ...runBase,
          driver: { kind: "stock", version: "744" },
          glitches: "none",
          frameTimesNs: steady,
        },
        {
          ...runBase,
          driver: { kind: "custom", source: "purple-turnip", release: "v1" },
          glitches: "crashed",
          frameTimesNs: steady,
        },
        {
          ...runBase,
          driver: { kind: "custom", source: "k11mch1", release: "v2" },
          glitches: "minor",
          frameTimesNs: [0],
        },
      ],
    };
    const [stock, crashed, tooShort] = scoreRuns(toRecord(session), HALF);
    expect(stock?.driver).toBe("stock");
    expect(stock?.score).toBeCloseTo(1, 4);
    expect(stock?.stuttersPerMinute).toBe(0);
    expect(crashed?.score).toBeNull();
    expect(crashed?.glitches).toBe("crashed");
    expect(tooShort).toMatchObject({
      driver: "k11mch1@v2",
      score: null,
      averageFps: null,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
  });

  test("scores every run of a typed session on its average when one lacks a 1% low", () => {
    const session: Submission = {
      ...sessionBase,
      entry: "typed",
      runs: [
        {
          ...runBase,
          driver: { kind: "stock", version: "744" },
          glitches: "none",
          averageFps: 60,
          onePercentLowFps: 30,
        },
        {
          ...runBase,
          driver: { kind: "custom", source: "purple-turnip", release: "v1" },
          glitches: "none",
          averageFps: 50,
          onePercentLowFps: null,
        },
      ],
    };
    const [stock, custom] = scoreRuns(toRecord(session), HALF);
    expect(stock?.score).toBe(1);
    expect(custom?.score).toBeCloseTo(50 / 60, 10);
    expect(stock?.onePercentLowFps).toBe(30);
  });

  test("scores typed runs without stutters", () => {
    const session: Submission = {
      ...sessionBase,
      entry: "typed",
      runs: [
        {
          ...runBase,
          driver: { kind: "stock", version: "744" },
          glitches: "none",
          averageFps: 45,
          onePercentLowFps: null,
        },
        {
          ...runBase,
          driver: { kind: "custom", source: "purple-turnip", release: "v1" },
          glitches: "none",
          averageFps: 60,
          onePercentLowFps: 30,
        },
      ],
    };
    const [stock, custom] = scoreRuns(toRecord(session), HALF);
    expect(stock).toMatchObject({
      score: 0.75,
      averageFps: 45,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
    expect(custom?.score).toBe(1);
  });
});

describe("toRecord", () => {
  const recorded: Submission = {
    ...sessionBase,
    entry: "recorded",
    runs: [
      {
        ...runBase,
        driver: { kind: "stock", version: "744" },
        glitches: "none",
        frameTimesNs: steady,
      },
      {
        ...runBase,
        order: 1,
        driver: { kind: "custom", source: "purple-turnip", release: "v1" },
        glitches: "crashed",
        frameTimesNs: [0],
      },
    ],
  };

  test("keeps the session's fields", () => {
    expect(toRecord(recorded)).toMatchObject({
      id: sessionBase.id,
      deviceKey: sessionBase.deviceKey,
      game: "alpha-quest",
      entry: "recorded",
    });
  });

  test("measures a recorded run and drops its frame times", () => {
    const { runs } = toRecord(recorded);
    expect(runs[0]?.averageFps).toBeCloseTo(60, 4);
    expect(runs[0]?.onePercentLowFps).toBeCloseTo(60, 4);
    expect(runs[0]?.stuttersPerMinute).toBe(0);
    expect(runs.some((run) => "frameTimesNs" in run)).toBe(false);
  });

  test("measures a run with fewer than two frames as nulls", () => {
    expect(toRecord(recorded).runs[1]).toMatchObject({
      glitches: "crashed",
      averageFps: null,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
  });

  test("measures a crashed run as nulls, whatever frame times it carries", () => {
    const crashed = recorded.runs.map((run) =>
      run.glitches === "crashed" ? { ...run, frameTimesNs: [0, 1] } : run,
    );
    expect(toRecord({ ...recorded, runs: crashed }).runs[1]).toMatchObject({
      averageFps: null,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
  });

  test("copies a typed run's numbers, with no stutters", () => {
    const typed: Submission = {
      ...sessionBase,
      entry: "typed",
      runs: [
        {
          ...runBase,
          driver: { kind: "stock", version: "744" },
          glitches: "none",
          averageFps: 55,
          onePercentLowFps: 48,
        },
        {
          ...runBase,
          order: 1,
          driver: { kind: "custom", source: "purple-turnip", release: "v1" },
          glitches: "none",
          averageFps: 50,
          onePercentLowFps: null,
        },
      ],
    };
    expect(toRecord(typed).runs[0]).toMatchObject({
      averageFps: 55,
      onePercentLowFps: 48,
      stuttersPerMinute: null,
    });
  });
});
