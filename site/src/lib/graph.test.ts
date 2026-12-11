import { describe, expect, test } from "vitest";

import { deltaGraph, type GraphPoint } from "./graph.js";

const SIZE = { width: 600, height: 240 };

function points(...percents: (number | null)[]): GraphPoint[] {
  return percents.map((percent, index) => ({ number: index + 1, percent, best: index === 0 }));
}

describe("deltaGraph", () => {
  test("puts zero on the stock line, labeled stock", () => {
    const graph = deltaGraph(points(0.14, 0, -0.03), SIZE);
    const zero = graph.gridlines.find((line) => line.label === "stock");
    expect(zero?.y).toBe(graph.stockY);
    expect(graph.points[1]?.y).toBe(graph.stockY);
  });

  test("widens the range to whole 10% steps, always including zero", () => {
    const graph = deltaGraph(points(0.14, -0.03), SIZE);
    expect(graph.gridlines.map((line) => line.label)).toEqual(["+20%", "+10%", "stock", "−10%"]);
    const ys = graph.gridlines.map((line) => line.y);
    expect(ys).toEqual([...ys].sort((a, b) => a - b));
    expect(deltaGraph(points(0.05), SIZE).gridlines.map((line) => line.label)).toEqual([
      "+10%",
      "stock",
    ]);
  });

  test("gives the plot box inside the axis labels", () => {
    const { plot } = deltaGraph(points(0.1), SIZE);
    expect(plot.left).toBeGreaterThan(0);
    expect(plot.right).toBeLessThan(SIZE.width);
    expect(plot.top).toBeGreaterThanOrEqual(0);
    expect(plot.bottom).toBeLessThan(SIZE.height);
    const graph = deltaGraph(points(0.1, -0.2), SIZE);
    expect(graph.gridlines[0]?.y).toBe(graph.plot.top);
    expect(graph.gridlines.at(-1)?.y).toBe(graph.plot.bottom);
    for (const tick of graph.ticks) {
      expect(tick.x).toBeGreaterThan(graph.plot.left);
      expect(tick.x).toBeLessThan(graph.plot.right);
    }
  });

  test("widens the step for a big lead so the axis keeps a few labels", () => {
    expect(deltaGraph(points(2.5), SIZE).gridlines.map((line) => line.label)).toEqual([
      "+250%",
      "+200%",
      "+150%",
      "+100%",
      "+50%",
      "stock",
    ]);
    expect(deltaGraph(points(0.45, -0.3), SIZE).gridlines.map((line) => line.label)).toEqual([
      "+60%",
      "+40%",
      "+20%",
      "stock",
      "\u221220%",
      "\u221240%",
    ]);
  });

  test("keeps the coarsest step for a lead past every step", () => {
    const labels = deltaGraph(points(60), SIZE).gridlines.map((line) => line.label);
    expect(labels[0]).toBe("+6000%");
    expect(labels).toHaveLength(7);
  });

  test("spaces games evenly and numbers them", () => {
    const graph = deltaGraph(points(0.1, 0.2, 0.05), SIZE);
    expect(graph.ticks.map((tick) => tick.label)).toEqual(["1", "2", "3"]);
    const [a = 0, b = 0, c = 0] = graph.ticks.map((tick) => tick.x);
    expect(b - a).toBeCloseTo(c - b, 5);
    expect(graph.points.map((point) => point.x)).toEqual([a, b, c]);
  });

  test("draws ahead above the stock line and behind below it", () => {
    const graph = deltaGraph(points(0.1, -0.05), SIZE);
    expect(graph.points.map((point) => point.trend)).toEqual(["ahead", "behind"]);
    expect(graph.points[0]?.y).toBeLessThan(graph.stockY);
    expect(graph.points[1]?.y).toBeGreaterThan(graph.stockY);
    expect(graph.line).toMatch(/^M[\d.]+ [\d.]+ L[\d.]+ [\d.]+$/);
    expect(graph.area).toMatch(/^M.* Z$/);
  });

  test("skips games without a number and keeps best", () => {
    const graph = deltaGraph(points(0.1, null, 0.2), SIZE);
    expect(graph.points).toHaveLength(2);
    expect(graph.points.map((point) => point.best)).toEqual([true, false]);
    expect(graph.ticks).toHaveLength(3);
  });

  test("draws nothing but the frame when no game has a number", () => {
    const graph = deltaGraph(points(null, null), SIZE);
    expect(graph.line).toBe("");
    expect(graph.area).toBe("");
    expect(graph.points).toEqual([]);
    expect(deltaGraph([], SIZE).gridlines.map((line) => line.label)).toEqual(["+10%", "stock"]);
  });
});
