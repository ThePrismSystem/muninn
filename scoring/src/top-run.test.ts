import { describe, expect, test } from "vitest";

import {
  changeRuns,
  device,
  recordedSession,
  typedSession,
  type RunSpec,
  type SessionChanges,
} from "./testing/fixtures.js";
import { topRun } from "./top-run.js";

import type { Session } from "@muninn/shared";

const PURPLE = "purple-turnip@v1";
const K11 = "k11mch1@v2";
/** Every driver these tests use, ranked. */
const ALL = new Set(["stock", PURPLE, K11]);

const CAPS = {
  tuner: { app: "clustertune", profile: "Medium Underclock" },
  cpu: [
    { firstCore: 0, maxKhz: 1785600, stockMaxKhz: 2016000 },
    { firstCore: 3, maxKhz: null, stockMaxKhz: 2803200 },
  ],
  gpu: { maxHz: 550000000, stockMaxHz: 680000000 },
};

function recorded(runs: readonly RunSpec[], changes: SessionChanges = {}): Session {
  return { ...recordedSession({ device: device(1), runs }), ...changes };
}

function typed(runs: readonly RunSpec[], changes: SessionChanges = {}): Session {
  return { ...typedSession({ device: device(2), runs }), ...changes };
}

/** The session with every run's 1% low set to [low]. */
function withLow(session: Session, low: number): Session {
  return changeRuns(session, () => ({ onePercentLowFps: low }));
}

describe("topRun", () => {
  test("picks the fastest run and carries its session's settings", () => {
    const slow = recorded([
      { driver: "stock", fps: 30 },
      { driver: K11, fps: 33 },
    ]);
    const fast = recorded(
      [
        { driver: "stock", fps: 31 },
        { driver: PURPLE, fps: 40, glitches: "minor" },
      ],
      {
        thorModel: "thor-max",
        submittedAt: "2026-12-05T10:00:00.000Z",
        performanceMode: "High performance",
        fanSetting: "Custom",
        fanSpeedPercent: 55,
        clocks: CAPS,
      },
    );
    const run = topRun([slow, fast], ALL);
    expect(run).toMatchObject({
      driver: PURPLE,
      glitches: "minor",
      entry: "recorded",
      submittedAt: "2026-12-05T10:00:00.000Z",
      thorModel: "thor-max",
      targetFps: 60,
      playerVersion: "1.4.1",
      performanceMode: "High performance",
      fanSetting: "Custom",
      fanSpeedPercent: 55,
      tuning: {
        profile: "Medium Underclock",
        cpuMaxKhz: [1785600, null],
        gpuMaxHz: 550000000,
      },
    });
    expect(run?.averageFps).toBeCloseTo(40, 5);
    expect(run?.onePercentLowFps).toBeCloseTo(40, 5);
    expect(run?.stuttersPerMinute).toBe(0);
  });

  test("leaves out runs marked major or crashed", () => {
    const run = topRun(
      [
        recorded([
          { driver: "stock", fps: 30 },
          { driver: PURPLE, fps: 60, glitches: "major" },
          { driver: K11, fps: 50, glitches: "crashed" },
        ]),
      ],
      ALL,
    );
    expect(run?.driver).toBe("stock");
  });

  test("prefers a recorded run to a faster typed one", () => {
    const run = topRun(
      [
        typed([
          { driver: "stock", fps: 50 },
          { driver: PURPLE, fps: 119 },
        ]),
        recorded([
          { driver: "stock", fps: 30 },
          { driver: PURPLE, fps: 33 },
        ]),
      ],
      ALL,
    );
    expect(run?.entry).toBe("recorded");
    expect(run?.averageFps).toBeCloseTo(33, 5);
  });

  test("takes the fastest typed run when nothing was recorded", () => {
    const run = topRun(
      [
        typed([
          { driver: "stock", fps: 50 },
          { driver: PURPLE, fps: 55 },
        ]),
      ],
      ALL,
    );
    expect(run).toMatchObject({
      entry: "typed",
      driver: PURPLE,
      averageFps: 55,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
  });

  test("breaks a tie by 1% low, with an unknown one last", () => {
    const runs = [{ driver: PURPLE, fps: 60 }];
    const unknown = typed(runs, { thorModel: "thor-base" });
    const low = withLow(typed(runs, { thorModel: "thor-pro" }), 40);
    const high = withLow(typed(runs, { thorModel: "thor-max" }), 45);
    expect(topRun([unknown, low, high], ALL)?.thorModel).toBe("thor-max");
    expect(topRun([unknown, low], ALL)?.thorModel).toBe("thor-pro");
  });

  test("then takes the newer session, then the lower id", () => {
    const runs = [{ driver: PURPLE, fps: 60 }];
    const at = (submittedAt: string, id: string, thorModel: string) =>
      typed(runs, { submittedAt, id, thorModel });
    const older = at(
      "2026-12-01T10:00:00.000Z",
      "00000000-0000-4000-8000-000000000000",
      "thor-base",
    );
    const newer = at(
      "2026-12-02T10:00:00.000Z",
      "22222222-2222-4222-8222-222222222222",
      "thor-pro",
    );
    const lower = at(
      "2026-12-02T10:00:00.000Z",
      "11111111-1111-4111-8111-111111111111",
      "thor-max",
    );
    expect(topRun([older, newer], ALL)?.thorModel).toBe("thor-pro");
    expect(topRun([older, newer, lower], ALL)?.thorModel).toBe("thor-max");
    expect(topRun([lower, newer, older], ALL)?.thorModel).toBe("thor-max");
  });

  test("takes only the runs of the drivers it's given", () => {
    const sessions = [
      recorded([
        { driver: "stock", fps: 30 },
        { driver: PURPLE, fps: 33 },
        { driver: K11, fps: 119 },
      ]),
    ];
    expect(topRun(sessions, new Set(["stock", PURPLE]))).toMatchObject({ driver: PURPLE });
    expect(topRun(sessions, new Set())).toBeNull();
  });

  test("is null when every run crashed", () => {
    expect(
      topRun(
        [
          recorded([
            { driver: "stock", fps: 0, glitches: "crashed" },
            { driver: PURPLE, fps: 0, glitches: "crashed" },
          ]),
        ],
        ALL,
      ),
    ).toBeNull();
  });

  test("drops a mode, fan setting, profile or version it doesn't know", () => {
    const run = topRun(
      [
        recorded([{ driver: PURPLE, fps: 40 }], {
          performanceMode: "visit example.com",
          fanSetting: "visit example.com",
          playerVersion: "visit example.com",
          clocks: { ...CAPS, tuner: { app: "clustertune", profile: "visit example.com" } },
        }),
      ],
      ALL,
    );
    expect(run).toMatchObject({ performanceMode: null, fanSetting: null, playerVersion: null });
    expect(run?.tuning).toEqual({
      profile: null,
      cpuMaxKhz: [1785600, null],
      gpuMaxHz: 550000000,
    });
  });

  test("drops a fan speed without the Custom fan setting", () => {
    const run = topRun(
      [recorded([{ driver: PURPLE, fps: 40 }], { fanSetting: "Smart", fanSpeedPercent: 55 })],
      ALL,
    );
    expect(run).toMatchObject({ fanSetting: "Smart", fanSpeedPercent: null });
  });

  test("has no tuning when the caps came from Android or weren't read", () => {
    const runs = [{ driver: PURPLE, fps: 40 }];
    expect(topRun([recorded(runs, { clocks: { ...CAPS, tuner: null } })], ALL)?.tuning).toBeNull();
    expect(topRun([recorded(runs, { clocks: null })], ALL)?.tuning).toBeNull();
    expect(topRun([recorded(runs)], ALL)?.tuning).toBeNull();
  });

  test("lists the CPU caps in core order", () => {
    const run = topRun(
      [
        recorded([{ driver: PURPLE, fps: 40 }], {
          clocks: { ...CAPS, cpu: [...CAPS.cpu].reverse() },
        }),
      ],
      ALL,
    );
    expect(run?.tuning?.cpuMaxKhz).toEqual([1785600, null]);
  });

  test("keeps a tuning whose GPU cap is unknown", () => {
    const run = topRun(
      [recorded([{ driver: PURPLE, fps: 40 }], { clocks: { ...CAPS, gpu: null } })],
      ALL,
    );
    expect(run?.tuning?.gpuMaxHz).toBeNull();
  });
});
