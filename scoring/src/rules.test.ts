import { readFileSync } from "node:fs";

import { submissionSchema } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import { identified, sessionIssues } from "./rules.js";
import {
  PURPLE,
  STOCK,
  VITA_NEXT,
  frameTimes,
  recordedSubmission,
  testRules,
  typedSubmission,
  type RecordedSubmission,
  type TypedSubmission,
} from "./testing/submissions.js";

/** A case in shared/fixtures/recorded-captures.json: frame times, some as evenly spaced runs. */
interface Capture {
  readonly name: string;
  readonly accepted: boolean;
  readonly frameTimesNs: readonly (number | { fromNs: number; stepNs: number; count: number })[];
}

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

  test("refuses a release its source hasn't published", () => {
    const madeUp = typedSubmission();
    madeUp.runs[1] = { ...typedRun(1, 30), driver: { ...PURPLE, release: "made-up" } };
    expect(paths(madeUp)).toEqual(["runs.1.driver.release"]);
    expect(paths(typedSubmission())).toEqual([]);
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

  test("refuse an average under 1 FPS other than a crash's 0", () => {
    expect(paths(typedSubmission({}, [30, 0.5]))).toEqual(["runs.1.averageFps"]);
    expect(paths(typedSubmission({}, [30, 1e-310]))).toEqual(["runs.1.averageFps"]);
    expect(paths(typedSubmission({}, [30, 1]))).toEqual([]);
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

  test("give the shared captures the verdict the app gives them", () => {
    const { captures } = JSON.parse(
      readFileSync(
        new URL("../../shared/fixtures/recorded-captures.json", import.meta.url),
        "utf8",
      ),
    ) as { captures: Capture[] };
    for (const capture of captures) {
      const frames = capture.frameTimesNs.flatMap((piece) =>
        typeof piece === "number"
          ? [piece]
          : Array.from({ length: piece.count }, (_, index) => piece.fromNs + index * piece.stepNs),
      );
      expect(paths(withFrames(frames)), capture.name).toEqual(
        capture.accepted ? [] : ["runs.1.frameTimesNs"],
      );
    }
  });

  test("refuse no frames unless the run crashed", () => {
    expect(paths(withFrames([]))).toEqual(["runs.1.frameTimesNs"]);
    expect(paths(withFrames([], "crashed"))).toEqual([]);
    expect(paths(withFrames(frameTimes(30, 0, 12), "crashed"))).toEqual([]);
  });
});

describe("a session in an app the catalog lacks", () => {
  const request = typedSubmission(VITA_NEXT);

  test("has no issues", () => {
    expect(sessionIssues(request, testRules)).toEqual([]);
  });

  test("needs an app beside the player other, and none beside a catalog player", () => {
    const missing = "app is needed for an app the catalog lacks";
    const extra = "app is only for an app the catalog lacks";
    const issuesOf = (submission: TypedSubmission) =>
      sessionIssues(submission, testRules).map((issue) => `${issue.path} ${issue.message}`);
    expect(issuesOf(typedSubmission({ player: "other" }))).toEqual([missing]);
    expect(issuesOf(typedSubmission({ player: "other", app: null }))).toEqual([missing]);
    expect(issuesOf(typedSubmission({ app: VITA_NEXT.app }))).toEqual([extra]);
  });

  test("needs one of the libraries that load a driver", () => {
    const app = { ...VITA_NEXT.app, libraries: ["libgsl_alloc_hook.so" as const] };
    expect(sessionIssues({ ...request, app }, testRules)).toEqual([
      { path: "app.libraries", message: "need libhook_impl.so or libmain_hook.so" },
    ]);
    const one = { ...VITA_NEXT.app, libraries: ["libmain_hook.so" as const] };
    expect(sessionIssues({ ...request, app: one }, testRules)).toEqual([]);
  });

  test("still needs a console, a game and a driver source from the catalog", () => {
    expect(paths({ ...request, console: "psp" })).toEqual(["console"]);
    expect(paths({ ...request, game: "beta-saga" })).toEqual(["game"]);
    const [stock, purple] = request.runs;
    const unknown = { ...purple, driver: { ...PURPLE, source: "nobody" } } as typeof stock;
    expect(paths({ ...request, runs: [stock, unknown] as typeof request.runs })).toEqual([
      "runs.1.driver.source",
    ]);
  });
});

describe("identified", () => {
  const request = typedSubmission(VITA_NEXT);
  const from = (name: string) => ({ ...VITA_NEXT.app, package: name });

  test("gives a session the player that has its package", () => {
    const named = identified({ ...request, app: from("dev.eden.duo") }, testRules);
    expect(named.player).toBe("eden-duo");
    expect(named).not.toHaveProperty("app");
    expect(named.runs).toEqual(request.runs);
  });

  test.each([
    ["no player has the package", {}, "org.example.vita.next"],
    ["the name is one every object has", {}, "constructor"],
    ["the player doesn't run the console", { console: "3ds" }, "dev.eden.duo"],
    ["the player can't load custom drivers", { console: "3ds" }, "test.stock.only"],
  ])("leaves a session as it is when %s", (_name, change, packageName) => {
    const session = { ...request, ...change, app: from(packageName) };
    expect(identified(session, testRules)).toBe(session);
  });

  test("leaves a catalog player's session as it is", () => {
    const session = typedSubmission();
    expect(identified(session, testRules)).toBe(session);
    const both = typedSubmission({ app: from("test.peanuts") });
    expect(identified(both, testRules)).toBe(both);
  });
});
