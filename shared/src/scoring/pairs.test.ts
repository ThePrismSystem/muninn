import { describe, expect, test } from "vitest";

import { sessionPairs } from "./pairs.js";

import type { ScoredRun } from "./score.js";

function run(driver: string, score: number | null): ScoredRun {
  return {
    driver,
    glitches: score === null ? "crashed" : "none",
    averageFps: null,
    onePercentLowFps: null,
    stuttersPerMinute: null,
    score,
  };
}

describe("sessionPairs", () => {
  test("compares every pair of drivers in string order", () => {
    const pairs = sessionPairs([
      run("stock", 0.8),
      run("purple-turnip@v1", 0.9),
      run("k11mch1@v2", 0.6),
    ]);
    expect(pairs).toHaveLength(3);
    for (const pair of pairs) {
      expect(pair.a < pair.b).toBe(true);
    }
    const purpleVsStock = pairs.find((pair) => pair.a === "purple-turnip@v1" && pair.b === "stock");
    expect(purpleVsStock?.logRatio).toBeCloseTo(Math.log(0.9 / 0.8), 10);
  });

  test("leaves a crashed driver out of every pair", () => {
    const pairs = sessionPairs([
      run("stock", 0.8),
      run("purple-turnip@v1", null),
      run("k11mch1@v2", 0.6),
    ]);
    expect(pairs).toHaveLength(1);
    expect(pairs[0]).toMatchObject({ a: "k11mch1@v2", b: "stock" });
    expect(pairs[0]?.logRatio).toBeCloseTo(Math.log(0.6 / 0.8), 10);
  });

  test("uses the mean log score of a driver run twice", () => {
    const pairs = sessionPairs([
      run("stock", 0.5),
      run("purple-turnip@v1", 0.4),
      run("purple-turnip@v1", 0.9),
    ]);
    expect(pairs).toHaveLength(1);
    expect(pairs[0]?.logRatio).toBeCloseTo((Math.log(0.4) + Math.log(0.9)) / 2 - Math.log(0.5), 10);
  });
});
