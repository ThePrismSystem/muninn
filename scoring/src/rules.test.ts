import { readFileSync } from "node:fs";

import { submissionSchema } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import { sessionIssues } from "./rules.js";
import {
  PURPLE,
  STOCK,
  frameTimes,
  recordedSubmission,
  testRules,
  typedSubmission,
  type RecordedSubmission,
  type TypedSubmission,
} from "./testing/submissions.js";

function paths(submission: RecordedSubmission | TypedSubmission): string[] {
  return sessionIssues(submission, testRules).map((issue) => issue.path);
}

function recordedRun(order: number, frameTimesNs: number[], glitches = "none" as const) {
  return {
    order,
    driver: order === 0 ? STOCK : PURPLE,
    startTempC: 38,
    endTempC: 41,
    glitches,
    frameTimesNs,
  };
}

function typedRun(order: number, averageFps: number, onePercentLowFps: number | null = null) {
  return {
    order,
    driver: order === 0 ? STOCK : PURPLE,
    startTempC: 38,
    endTempC: 41,
    glitches: "none" as const,
    averageFps,
    onePercentLowFps,
  };
}

describe("a valid session", () => {
  test("of each entry mode has no issues", () => {
    expect(sessionIssues(recordedSubmission(), testRules)).toEqual([]);
    expect(sessionIssues(typedSubmission(), testRules)).toEqual([]);
  });

  test("of the app's typed session fixture has no issues", () => {
    const fixture = submissionSchema.parse(
      JSON.parse(
        readFileSync(
          new URL("../../shared/fixtures/submission-typed.json", import.meta.url),
          "utf8",
        ),
      ),
    );
    expect(sessionIssues(fixture, testRules)).toEqual([]);
  });

  test("of the app's recorded session fixture has no issues", () => {
    const fixture = submissionSchema.parse(
      JSON.parse(
        readFileSync(
          new URL("../../shared/fixtures/submission-recorded.json", import.meta.url),
          "utf8",
        ),
      ),
    );
    expect(sessionIssues(fixture, testRules)).toEqual([]);
  });

  test("runs a console game on a native port", () => {
    expect(paths(typedSubmission({ player: "peanuts-native", game: "alpha-quest" }))).toEqual([]);
  });

  test("refuses a native port named as its own game", () => {
    const submission = typedSubmission({ player: "peanuts-native", game: "peanuts-native" });
    expect(sessionIssues(submission, testRules)).toContainEqual({
      path: "game",
      message: "isn't one of this console's games",
    });
  });
});

describe("the catalog", () => {
  test.each([
    ["an unknown Thor model", { thorModel: "thor-ultra" }, "thorModel"],
    ["an unknown console", { console: "wii-u", game: "alpha-quest" }, "console"],
    ["an unknown player", { player: "no-such-player" }, "player"],
    ["a player that doesn't run the console", { console: "3ds", game: "beta-saga" }, "player"],
    ["a player without Vulkan", { console: "3ds", player: "gl-only", game: "beta-saga" }, "player"],
    ["a game the console doesn't list", { game: "beta-saga" }, "game"],
    ["an object property as a Thor model", { thorModel: "constructor" }, "thorModel"],
    ["an object property as a console", { console: "constructor" }, "console"],
    ["an object property as a player", { player: "constructor" }, "player"],
    ["an object property as a game", { game: "constructor" }, "game"],
  ])("refuses %s", (_name, overrides: Partial<TypedSubmission>, path) => {
    expect(paths(typedSubmission(overrides))).toContain(path);
  });

  test("refuses a custom driver from an unknown source, and any custom driver in a player without them", () => {
    const unknown = typedSubmission();
    unknown.runs[1] = {
      ...typedRun(1, 30),
      driver: { kind: "custom", source: "nobody", release: "v1" },
    };
    expect(paths(unknown)).toEqual(["runs.1.driver.source"]);
    const noCustom = typedSubmission({ console: "3ds", player: "stock-only", game: "beta-saga" });
    expect(paths(noCustom)).toEqual(["runs.1.driver"]);
  });

  test("accepts any release tag of a known source", () => {
    const fresh = typedSubmission();
    fresh.runs[1] = { ...typedRun(1, 30), driver: { ...PURPLE, release: "released-an-hour-ago" } };
    expect(paths(fresh)).toEqual([]);
  });
});

describe("the runs", () => {
  test("need two different drivers", () => {
    const same = typedSubmission();
    same.runs[1] = { ...typedRun(1, 30), driver: STOCK };
    expect(paths(same)).toEqual(["runs"]);
  });

  test.each([
    ["a repeated order", [0, 0]],
    ["a gap in the orders", [0, 2]],
  ])("refuse %s", (_name, orders) => {
    const session = typedSubmission();
    session.runs = [typedRun(orders[0] ?? 0, 30), { ...typedRun(1, 30), order: orders[1] ?? 0 }];
    expect(paths(session)).toEqual(["runs"]);
  });
});

describe("typed runs", () => {
  test("refuse an average above 120 FPS", () => {
    expect(paths(typedSubmission({}, [30, 121]))).toEqual(["runs.1.averageFps"]);
  });

  test("accept exactly 120 FPS", () => {
    expect(paths(typedSubmission({}, [30, 120]))).toEqual([]);
  });

  test("refuse a 1% low above the average", () => {
    const session = typedSubmission();
    session.runs[0] = typedRun(0, 30, 31);
    expect(paths(session)).toEqual(["runs.0.onePercentLowFps"]);
  });

  test("refuse 0 FPS unless the run crashed", () => {
    const zero = typedSubmission({}, [30, 0]);
    expect(paths(zero)).toEqual(["runs.1.averageFps"]);
    const crashed = typedSubmission({}, [30, 0]);
    crashed.runs[1] = { ...typedRun(1, 0), glitches: "crashed" };
    expect(paths(crashed)).toEqual([]);
  });
});

describe("recorded runs", () => {
  function withFrames(frames: number[], glitches: "none" | "crashed" = "none"): RecordedSubmission {
    return recordedSubmission({
      runs: [recordedRun(0, frameTimes(30)), { ...recordedRun(1, frames), glitches }],
    });
  }

  test("accept 120.4 FPS from timestamp jitter, and refuse 125", () => {
    expect(paths(withFrames(frameTimes(120.4)))).toEqual([]);
    expect(paths(withFrames(frameTimes(125)))).toEqual(["runs.1.frameTimesNs"]);
  });

  test("must cover the whole capture", () => {
    expect(paths(withFrames(frameTimes(30, 55, 60)))).toEqual(["runs.1.frameTimesNs"]);
    expect(paths(withFrames(frameTimes(30, 0, 50)))).toEqual(["runs.1.frameTimesNs"]);
    expect(paths(withFrames(frameTimes(30, 0, 62)))).toEqual(["runs.1.frameTimesNs"]);
    expect(paths(withFrames(frameTimes(30, 0.9, 59.1)))).toEqual([]);
  });

  test("need frame times that only go forward", () => {
    const frames = frameTimes(30);
    frames[10] = frames[9] ?? 0;
    expect(paths(withFrames(frames))).toEqual(["runs.1.frameTimesNs"]);
  });

  test("refuse no frames unless the run crashed", () => {
    expect(paths(withFrames([]))).toEqual(["runs.1.frameTimesNs"]);
    expect(paths(withFrames([], "crashed"))).toEqual([]);
    expect(paths(withFrames(frameTimes(30, 0, 12), "crashed"))).toEqual([]);
  });
});
