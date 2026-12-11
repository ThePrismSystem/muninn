import { describe, expect, test } from "vitest";

import { fitAgainstStock, type PairEdge } from "./fit.js";

function edge(a: string, b: string, logRatio: number, weight = 1): PairEdge {
  return { a, b, logRatio, weight };
}

describe("fitAgainstStock", () => {
  test("a direct comparison with stock", () => {
    const scores = fitAgainstStock([edge("x", "stock", Math.log(1.2))]);
    expect(scores.get("x")).toBeCloseTo(Math.log(1.2), 10);
    expect(scores.get("stock")).toBe(0);
  });

  test("connects a driver never run against stock", () => {
    const scores = fitAgainstStock([
      edge("stock", "x", -Math.log(1.1)),
      edge("y", "x", Math.log(1.2)),
    ]);
    expect(scores.get("x")).toBeCloseTo(Math.log(1.1), 10);
    expect(scores.get("y")).toBeCloseTo(Math.log(1.1) + Math.log(1.2), 10);
  });

  test("finds the least-squares answer when comparisons disagree", () => {
    const scores = fitAgainstStock([
      edge("x", "stock", 0.1),
      edge("y", "stock", 0.3),
      edge("y", "x", 0.1),
    ]);
    expect(scores.get("x")).toBeCloseTo(0.4 / 3, 4);
    expect(scores.get("y")).toBeCloseTo(0.8 / 3, 4);
  });

  test("weights each comparison", () => {
    const scores = fitAgainstStock([edge("x", "stock", 0.1, 3), edge("x", "stock", 0.5, 1)]);
    expect(scores.get("x")).toBeCloseTo(0.2, 10);
  });

  test("neverComparedWithStock", () => {
    expect(fitAgainstStock([edge("w", "z", 0.2)]).size).toBe(0);
    const scores = fitAgainstStock([edge("w", "z", 0.2), edge("x", "stock", 0.1)]);
    expect([...scores.keys()].sort()).toEqual(["stock", "x"]);
  });
});
