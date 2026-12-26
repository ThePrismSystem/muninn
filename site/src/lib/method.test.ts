import { describe, expect, test } from "vitest";

import { loadSiteData } from "./data.js";
import { weightText } from "./method.js";

const { config } = loadSiteData().dataset;

describe("weightText", () => {
  test("words the sample's weights", () => {
    expect(weightText(config)).toEqual({ typed: "half as much as", blend: "with equal weight" });
  });

  test("shows typed runs as a share of recorded ones", () => {
    expect(weightText({ ...config, recordedWeight: 2, typedWeight: 1 }).typed).toBe(
      "half as much as",
    );
    expect(weightText({ ...config, recordedWeight: 2, typedWeight: 1.5 }).typed).toBe(
      "75% as much as",
    );
  });

  test("shows the run score's weights as shares of their sum", () => {
    const runScoreWeights = { average: 3, onePercentLow: 1 };
    expect(weightText({ ...config, runScoreWeights }).blend).toBe(
      "weighting the average 75% and the 1% low 25%",
    );
  });
});
