import { describe, expect, test } from "vitest";

import { SAMPLE_DATA_DIR, loadSiteData } from "./data.js";
import { topRunView, type Fact } from "./top-run.js";

import type { TopRun } from "@muninn/shared";

const data = loadSiteData(SAMPLE_DATA_DIR);
const CLOCKS = ["Clocks", "CPU caps", "GPU cap"];

function sampleRun(): TopRun {
  const run = data.dataset.results
    .find((entry) => entry.player === "asterwake")
    ?.games.find((entry) => entry.game === "tears-of-the-kingdom")?.topRun;
  if (run === undefined || run === null) {
    throw new Error("the sample has no Asterwake top run");
  }
  return run;
}

const run = sampleRun();
const view = (change: Partial<TopRun> = {}) => topRunView(data, { ...run, ...change });

describe("topRunView", () => {
  test("shows the run and the settings its session used", () => {
    expect(view()).toEqual({
      averageFps: "37.2",
      unitAndDriver: "fps with Mr. Purple Turnip T22",
      source: {
        repository: "MrPurple666/purple-turnip",
        url: expect.stringContaining("https://github.com/MrPurple666/purple-turnip/releases"),
      },
      onePercentLowFps: "30.4",
      stuttersPerMinute: "0.0",
      minorGlitches: false,
      facts: [
        { label: "Thor", value: "Thor Max" },
        { label: "Performance mode", value: "High performance" },
        { label: "Fan", value: "Custom · 80%" },
        { label: "Clocks", value: "Medium Underclock" },
        { label: "CPU caps", value: "1.79, 2.80, 2.59\u00A0GHz" },
        { label: "GPU cap", value: "550\u00A0MHz" },
        { label: "Player version", value: "1.0.13" },
        { label: "Target", value: "60\u00A0fps" },
      ],
      origin: "Recorded 10 Dec 2026",
    });
  });

  test("leaves out settings nobody knows", () => {
    const bare = view({
      playerVersion: null,
      performanceMode: null,
      fanSetting: null,
      fanSpeedPercent: null,
      tuning: null,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    });
    expect(bare.facts.map((fact) => fact.label)).toEqual(["Thor", "Target"]);
    expect(bare.onePercentLowFps).toBe("n/a");
    expect(bare.stuttersPerMinute).toBe("n/a");
  });

  test("names a fan setting without a speed", () => {
    expect(view({ fanSetting: "Sport", fanSpeedPercent: null }).facts).toContainEqual({
      label: "Fan",
      value: "Sport",
    });
  });

  test("names only the clocks it knows", () => {
    const clocks = (tuning: TopRun["tuning"]): Fact[] =>
      view({ tuning }).facts.filter((fact) => CLOCKS.includes(fact.label));
    expect(clocks({ profile: null, cpuMaxKhz: [1_785_600, null], gpuMaxHz: null })).toEqual([
      { label: "CPU caps", value: "1.79, unread\u00A0GHz" },
    ]);
    expect(clocks({ profile: "Stock", cpuMaxKhz: [2_016_000], gpuMaxHz: null })).toEqual([
      { label: "Clocks", value: "Stock" },
      { label: "CPU caps", value: "2.02\u00A0GHz" },
    ]);
  });

  test("marks a typed run unverified", () => {
    expect(view({ entry: "typed" }).origin).toBe("Typed in 10 Dec 2026 · unverified");
  });

  test("says when the run had minor glitches", () => {
    expect(view({ glitches: "minor" }).minorGlitches).toBe(true);
  });

  test("names stock, and a Thor the catalog lacks", () => {
    const stock = view({ driver: "stock", thorModel: "thor-next", targetFps: 59.94 });
    expect(stock.unitAndDriver).toBe("fps with the stock driver");
    expect(stock.source).toBeNull();
    expect(stock.facts[0]?.value).toBe("thor-next");
    expect(stock.facts.at(-1)?.value).toBe("59.94\u00A0fps");
  });
});
