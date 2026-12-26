import { describe, expect, test } from "vitest";

import { scoringConfigSchema } from "./config.js";
import { datasetSchema } from "./schema.js";

const config = {
  runScoreWeights: { average: 0.5, onePercentLow: 0.5 },
  recordedWeight: 1,
  typedWeight: 0.5,
  halfLifeDays: 90,
  minDevices: 3,
  glitchFlagDevices: 2,
  recommendMargin: 0.03,
  maintainerDevices: ["c".repeat(16)],
};

const gameDriver = {
  driver: "purple-turnip@v25.1.0",
  percent: 0.12,
  ranked: true,
  forThisGpu: true,
  devices: 4,
  models: ["thor-pro", "thor-max"],
  maintainerTested: false,
  unverified: false,
  flagged: false,
  minorGlitchDevices: 1,
  averageFps: 57.2,
  onePercentLowFps: 41.5,
  stuttersPerMinute: 2.5,
};

const topRun = {
  driver: "purple-turnip@v25.1.0",
  averageFps: 58.4,
  onePercentLowFps: 43.1,
  stuttersPerMinute: 1,
  glitches: "none",
  entry: "recorded",
  submittedAt: "2026-12-09T18:00:00Z",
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
};

const summary = {
  driver: gameDriver.driver,
  percent: gameDriver.percent,
  ranked: true,
  forThisGpu: true,
  devices: 4,
  models: gameDriver.models,
  maintainerTested: false,
  unverified: false,
  games: 1,
  flaggedGames: [],
};

const dataset = {
  formatVersion: 1,
  generatedAt: "2026-12-10T03:00:00Z",
  license: "CC-BY-4.0",
  config,
  results: [
    {
      gpuGroup: "adreno-740",
      console: "switch",
      player: "eden-duo",
      recommendation: { kind: "driver", driver: "purple-turnip@v25.1.0" },
      drivers: [summary],
      games: [{ game: "alpha-quest", drivers: [gameDriver], topRun }],
    },
  ],
};

function withGameDriver(changes: Record<string, unknown>) {
  const [result] = dataset.results;
  return {
    ...dataset,
    results: [
      {
        ...result,
        games: [{ game: "alpha-quest", drivers: [{ ...gameDriver, ...changes }], topRun }],
      },
    ],
  };
}

function withTopRun(run: unknown) {
  const [result] = dataset.results;
  return {
    ...dataset,
    results: [{ ...result, games: [{ game: "alpha-quest", drivers: [gameDriver], topRun: run }] }],
  };
}

describe("datasetSchema", () => {
  test("accepts a dataset", () => {
    expect(datasetSchema.safeParse(dataset).success).toBe(true);
    expect(
      datasetSchema.safeParse({
        ...dataset,
        results: [{ ...dataset.results[0], recommendation: { kind: "stock" } }],
      }).success,
    ).toBe(true);
  });

  test("accepts a driver with no score against stock", () => {
    expect(datasetSchema.safeParse(withGameDriver({ percent: null, ranked: false })).success).toBe(
      true,
    );
  });

  test.each([
    ["NaN", { percent: Number.NaN }],
    ["Infinity", { averageFps: Number.POSITIVE_INFINITY }],
    ["a negative device count", { devices: -1 }],
    ["an unknown key", { note: "fast" }],
  ])("rejects %s", (_name, changes) => {
    expect(datasetSchema.safeParse(withGameDriver(changes)).success).toBe(false);
  });

  test("accepts a game with no top run", () => {
    expect(datasetSchema.safeParse(withTopRun(null)).success).toBe(true);
  });

  test("accepts a top run whose settings weren't known", () => {
    const unknown = {
      ...topRun,
      playerVersion: null,
      performanceMode: null,
      fanSetting: null,
      fanSpeedPercent: null,
      tuning: null,
    };
    expect(datasetSchema.safeParse(withTopRun(unknown)).success).toBe(true);
  });

  test.each([
    ["with major glitches", { glitches: "major" }],
    ["without a frame rate", { averageFps: 0 }],
    ["naming its device", { device: "c".repeat(16) }],
    ["with a fan setting nobody can pick", { fanSetting: "Buy my course" }],
    ["with a profile ClusterTune doesn't ship", { tuning: { ...topRun.tuning, profile: "Mine" } }],
  ])("rejects a top run %s", (_name, changes) => {
    expect(datasetSchema.safeParse(withTopRun({ ...topRun, ...changes })).success).toBe(false);
  });

  test("rejects a device key where a pseudonym belongs", () => {
    const withKey = { ...config, maintainerDevices: ["c".repeat(64)] };
    expect(datasetSchema.safeParse({ ...dataset, config: withKey }).success).toBe(false);
    // The config sits in the public repository, so it names devices as the dataset does.
    expect(scoringConfigSchema.safeParse(withKey).success).toBe(false);
    expect(scoringConfigSchema.safeParse(config).success).toBe(true);
  });

  test("rejects another license or format version", () => {
    expect(datasetSchema.safeParse({ ...dataset, license: "CC-BY-SA-4.0" }).success).toBe(false);
    expect(datasetSchema.safeParse({ ...dataset, formatVersion: 2 }).success).toBe(false);
  });
});
