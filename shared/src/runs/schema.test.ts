import { describe, expect, test } from "vitest";

import { driverId, runExportSchema, sessionSchema } from "./schema.js";

const runBase = { order: 0, startTempC: 38.5, endTempC: 41, glitches: "none" };

const recorded = {
  id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11",
  deviceKey: "a".repeat(64),
  submittedAt: "2026-12-01T10:00:00Z",
  status: "accepted",
  entry: "recorded",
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
  runs: [
    { ...runBase, driver: { kind: "stock", version: "744.12" }, frameTimesNs: [0, 16_666_667] },
    {
      ...runBase,
      order: 1,
      driver: { kind: "custom", source: "purple-turnip", release: "v25.1.0" },
      frameTimesNs: [0, 16_666_667],
    },
  ],
};

const typed = {
  ...recorded,
  entry: "typed",
  runs: [
    {
      ...runBase,
      driver: { kind: "stock", version: "744.12" },
      averageFps: 48,
      onePercentLowFps: 31,
    },
    {
      ...runBase,
      order: 1,
      driver: { kind: "custom", source: "purple-turnip", release: "v25.1.0" },
      averageFps: 55,
      onePercentLowFps: null,
    },
  ],
};

describe("sessionSchema", () => {
  test("accepts a recorded and a typed session", () => {
    expect(sessionSchema.safeParse(recorded).success).toBe(true);
    expect(sessionSchema.safeParse(typed).success).toBe(true);
  });

  test.each([
    [
      "a typed run carrying frame times",
      { ...typed, runs: [{ ...typed.runs[0], frameTimesNs: [0, 1] }, typed.runs[1]] },
    ],
    ["a misspelled key", { ...recorded, plyer: "eden-duo" }],
    ["the OpenGL renderer", { ...recorded, renderer: "opengl" }],
    ["a single run", { ...recorded, runs: [recorded.runs[0]] }],
    ["a target above the panel's 120 Hz", { ...recorded, targetFps: 144 }],
  ])("rejects %s", (_name, session) => {
    expect(sessionSchema.safeParse(session).success).toBe(false);
  });

  test("an export holds sessions and hidden devices", () => {
    const parsed = runExportSchema.safeParse({
      exportedAt: "2026-12-10T03:00:00Z",
      sessions: [recorded, typed],
      hiddenDevices: ["b".repeat(64)],
    });
    expect(parsed.success).toBe(true);
  });
});

describe("driverId", () => {
  test("names stock and custom drivers", () => {
    expect(driverId({ kind: "stock", version: "744.12" })).toBe("stock");
    expect(driverId({ kind: "custom", source: "purple-turnip", release: "v25.1.0" })).toBe(
      "purple-turnip@v25.1.0",
    );
  });
});
