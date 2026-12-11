import { describe, expect, test } from "vitest";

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
      games: [{ game: "alpha-quest", drivers: [gameDriver] }],
    },
  ],
};

function withGameDriver(changes: Record<string, unknown>) {
  const [result] = dataset.results;
  return {
    ...dataset,
    results: [
      { ...result, games: [{ game: "alpha-quest", drivers: [{ ...gameDriver, ...changes }] }] },
    ],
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

  test("rejects a device key where a pseudonym belongs", () => {
    const withKey = { ...dataset, config: { ...config, maintainerDevices: ["c".repeat(64)] } };
    expect(datasetSchema.safeParse(withKey).success).toBe(false);
  });

  test("rejects another license or format version", () => {
    expect(datasetSchema.safeParse({ ...dataset, license: "CC-BY-SA-4.0" }).success).toBe(false);
    expect(datasetSchema.safeParse({ ...dataset, formatVersion: 2 }).success).toBe(false);
  });
});
