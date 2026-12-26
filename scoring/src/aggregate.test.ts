import { readFileSync } from "node:fs";

import { scoringConfigSchema, type DeviceKey, type ScoringConfig } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import {
  aggregatePairs,
  type DeviceObservation,
  median,
  sessionWeight,
  weightedMedian,
} from "./aggregate.js";
import { device } from "./testing/fixtures.js";

const DAY_MS = 86_400_000;
const config: ScoringConfig = scoringConfigSchema.parse(
  JSON.parse(readFileSync(new URL("../config.json", import.meta.url), "utf8")),
);

describe("the scoring config", () => {
  test("holds the spec's values", () => {
    expect(config).toMatchObject({
      runScoreWeights: { average: 0.5, onePercentLow: 0.5 },
      recordedWeight: 1,
      typedWeight: 0.5,
      halfLifeDays: 90,
      minDevices: 3,
      glitchFlagDevices: 2,
      recommendMargin: 0.03,
    });
  });
});

describe("median", () => {
  test("takes the middle value, or the mean of the middle two", () => {
    expect(median([3, 1, 2])).toBe(2);
    expect(median([1, 2, 3, 4])).toBe(2.5);
  });

  test("refuses an empty list", () => {
    expect(() => median([])).toThrow();
  });
});

describe("weightedMedian", () => {
  test("finds where the cumulative weight reaches half", () => {
    const item = (value: number, weight: number) => ({ value, weight });
    expect(weightedMedian([item(1, 1), item(2, 1), item(3, 1)])).toBe(2);
    expect(weightedMedian([item(1, 1), item(3, 1)])).toBe(2);
    expect(weightedMedian([item(10, 1), item(1, 3)])).toBe(1);
  });

  test("refuses an empty list", () => {
    expect(() => weightedMedian([])).toThrow();
  });
});

describe("sessionWeight", () => {
  const asOf = new Date("2026-12-10T00:00:00Z");
  const daysBefore = (days: number) => new Date(asOf.getTime() - days * DAY_MS);

  test("halves every 90 days and counts typed sessions half", () => {
    expect(sessionWeight("recorded", daysBefore(90), asOf, config)).toBeCloseTo(0.5, 10);
    expect(sessionWeight("typed", asOf, asOf, config)).toBe(0.5);
    expect(sessionWeight("typed", daysBefore(180), asOf, config)).toBeCloseTo(0.125, 10);
  });

  test("treats a future date as today", () => {
    expect(sessionWeight("recorded", daysBefore(-1), asOf, config)).toBe(1);
  });
});

describe("aggregatePairs", () => {
  const combo = {
    gpuGroup: "adreno-740",
    console: "switch",
    player: "eden-duo",
    game: "alpha-quest",
    a: "purple-turnip@v1",
    b: "stock",
  } as const;
  const observe = (
    device: DeviceKey,
    logRatio: number,
    game: string = combo.game,
  ): DeviceObservation => ({
    ...combo,
    game,
    device,
    logRatio,
    weight: 1,
  });

  test("oneDeviceOneVote", () => {
    const busy = Array.from({ length: 20 }, () => observe(device(1), 0.5));
    const [result] = aggregatePairs([...busy, observe(device(2), -0.1), observe(device(3), -0.1)]);
    expect(result).toMatchObject({ ...combo, logRatio: -0.1, devices: 3, weight: 3 });
  });

  test("weights each device by the mean weight of its sessions", () => {
    const [result] = aggregatePairs([
      { ...observe(device(1), 0.2), weight: 1 },
      { ...observe(device(1), 0.4), weight: 0.5 },
    ]);
    expect(result?.logRatio).toBeCloseTo(0.3, 10);
    expect(result?.weight).toBeCloseTo(0.75, 10);
  });

  test("keeps each game apart", () => {
    const results = aggregatePairs([
      observe(device(1), 0.1),
      observe(device(1), 0.2, "beta-racer"),
    ]);
    expect(results.map((result) => result.game).sort()).toEqual(["alpha-quest", "beta-racer"]);
  });
});
