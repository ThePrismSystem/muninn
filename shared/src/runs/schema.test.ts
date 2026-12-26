import { readFileSync } from "node:fs";

import { describe, expect, test } from "vitest";

import { toRecord } from "../scoring/score.js";

import {
  MAX_RUNS,
  driverId,
  driverIdParts,
  runExportSchema,
  sessionRecordSchema,
  sessionSchema,
  submissionSchema,
  underclocked,
} from "./schema.js";

const runBase = { order: 0, startTempC: 38.5, endTempC: 41, glitches: "none" };

const recorded = {
  id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11",
  deviceKey: "a".repeat(64),
  signedAt: "2026-12-01T09:59:58Z",
  submittedAt: "2026-12-01T10:00:00Z",
  status: "accepted",
  entry: "recorded",
  thorModel: "thor-pro",
  gpu: "Adreno (TM) 740",
  androidBuild: "AYN-Thor-13-20240101",
  console: "switch",
  player: "eden-duo",
  playerVersion: "1.4.1",
  renderer: "vulkan",
  game: "alpha-quest",
  targetFps: 60,
  performanceMode: "performance",
  fanSetting: "auto",
  runs: [
    { ...runBase, driver: { kind: "stock", version: "744.12" }, frameTimesNs: [0, 16_666_667] },
    {
      ...runBase,
      order: 1,
      driver: { kind: "custom", source: "purple-turnip", release: "v25.1.0" },
      frameTimesNs: [0, 16_666_667],
    },
  ],
};

const typed = {
  ...recorded,
  entry: "typed",
  runs: [
    {
      ...runBase,
      driver: { kind: "stock", version: "744.12" },
      averageFps: 48,
      onePercentLowFps: 31,
    },
    {
      ...runBase,
      order: 1,
      driver: { kind: "custom", source: "purple-turnip", release: "v25.1.0" },
      averageFps: 55,
      onePercentLowFps: null,
    },
  ],
};

/** The stored forms: each run's metrics in place of its frame times. */
const measured = { averageFps: 60, onePercentLowFps: 58, stuttersPerMinute: 0 };
const storedRecorded = {
  ...recorded,
  runs: recorded.runs.map((run) => ({
    ...Object.fromEntries(Object.entries(run).filter(([key]) => key !== "frameTimesNs")),
    ...measured,
  })),
};
const storedTyped = {
  ...typed,
  runs: typed.runs.map((run) => ({ ...run, stuttersPerMinute: null })),
};

describe("sessionSchema", () => {
  test("accepts a recorded and a typed session", () => {
    expect(sessionSchema.safeParse(storedRecorded).success).toBe(true);
    expect(sessionSchema.safeParse(storedTyped).success).toBe(true);
  });

  test.each([
    [
      "a run carrying frame times",
      {
        ...storedRecorded,
        runs: [{ ...storedRecorded.runs[0], frameTimesNs: [0, 1] }, storedRecorded.runs[1]],
      },
    ],
    ["a pending status", { ...storedRecorded, status: "pending" }],
    ["a misspelled key", { ...storedRecorded, plyer: "eden-duo" }],
    ["the OpenGL renderer", { ...storedRecorded, renderer: "opengl" }],
    ["a single run", { ...storedRecorded, runs: [storedRecorded.runs[0]] }],
    ["a target above the panel's 120 Hz", { ...storedRecorded, targetFps: 144 }],
    [
      "more than MAX_RUNS runs",
      { ...storedRecorded, runs: manyRuns(storedRecorded.runs[0], MAX_RUNS + 1) },
    ],
  ])("rejects %s", (_name, session) => {
    expect(sessionSchema.safeParse(session).success).toBe(false);
  });

  test.each([
    [
      "a typed run with stutters",
      { ...storedTyped, runs: storedTyped.runs.map((run) => ({ ...run, stuttersPerMinute: 2 })) },
    ],
    [
      "a typed run without an average",
      { ...storedTyped, runs: storedTyped.runs.map((run) => ({ ...run, averageFps: null })) },
    ],
    ["recorded runs in a typed session", { ...storedRecorded, entry: "typed" }],
  ])("rejects %s, stored or as a record", (_name, session) => {
    expect(sessionSchema.safeParse(session).success).toBe(false);
    expect(sessionRecordSchema.safeParse(submissionOf(session)).success).toBe(false);
  });

  test("keeps a recorded run that couldn't be measured", () => {
    const unmeasured = { averageFps: null, onePercentLowFps: null, stuttersPerMinute: null };
    const crashed = { ...storedRecorded.runs[1], glitches: "crashed", ...unmeasured };
    const session = { ...storedRecorded, runs: [storedRecorded.runs[0], crashed] };
    expect(sessionSchema.safeParse(session).success).toBe(true);
  });

  test("an export holds sessions and hidden devices", () => {
    const parsed = runExportSchema.safeParse({
      exportedAt: "2026-12-10T03:00:00Z",
      sessions: [storedRecorded, storedTyped],
      hiddenDevices: ["b".repeat(64)],
    });
    expect(parsed.success).toBe(true);
  });
});

function manyRuns(run: object | undefined, count: number) {
  return Array.from({ length: count }, (_unused, order) => ({ ...run, order }));
}

const STORED_ONLY = new Set(["status", "submittedAt"]);

function submissionOf(session: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(session).filter(([key]) => !STORED_ONLY.has(key)));
}

describe("submissionSchema", () => {
  function withFrames(frames: readonly unknown[]) {
    const submission = submissionOf(recorded);
    return {
      ...submission,
      runs: [{ ...recorded.runs[0], frameTimesNs: frames }, recorded.runs[1]],
    };
  }

  test.each([
    ["a negative frame time", [0, -1]],
    ["a fractional frame time", [0, 1.5]],
    ["a frame time past 2^53", [0, 2 ** 53]],
    ["a string among the frame times", [0, "1"]],
  ])("rejects %s with one issue for the whole list", (_name, frames) => {
    const result = submissionSchema.safeParse(withFrames(frames));
    expect(result.error?.issues.map((issue) => issue.path.join("."))).toEqual([
      "runs.0.frameTimesNs",
    ]);
  });

  test("accepts a recorded and a typed submission", () => {
    expect(submissionSchema.safeParse(submissionOf(recorded)).success).toBe(true);
    expect(submissionSchema.safeParse(submissionOf(typed)).success).toBe(true);
  });

  test.each([
    ["a status", { ...submissionOf(recorded), status: "accepted" }],
    ["a submittedAt", { ...submissionOf(recorded), submittedAt: "2026-12-01T10:00:00Z" }],
    ["no signedAt", { ...submissionOf(recorded), signedAt: undefined }],
    [
      "more than MAX_RUNS runs",
      { ...submissionOf(recorded), runs: manyRuns(recorded.runs[0], MAX_RUNS + 1) },
    ],
    ["a 101-character GPU name", { ...submissionOf(recorded), gpu: "x".repeat(101) }],
    ["a newline in the player version", { ...submissionOf(recorded), playerVersion: "1.4\n.1" }],
    ["a blank fan setting", { ...submissionOf(recorded), fanSetting: "   " }],
    ["spaces around the build", { ...submissionOf(recorded), androidBuild: " AYN-13 " }],
    [
      "a right-to-left override in the GPU name",
      { ...submissionOf(recorded), gpu: "Adreno\u202E047" },
    ],
    [
      "a zero-width space in the version",
      { ...submissionOf(recorded), playerVersion: "1.4\u200B.1" },
    ],
    ["an uppercase session id", { ...submissionOf(recorded), id: recorded.id.toUpperCase() }],
    [
      "a release with a control character",
      {
        ...submissionOf(recorded),
        runs: [
          recorded.runs[0],
          {
            ...recorded.runs[1],
            driver: { kind: "custom", source: "purple-turnip", release: "v1\u0007" },
          },
        ],
      },
    ],
  ])("rejects %s", (_name, submission) => {
    expect(submissionSchema.safeParse(submission).success).toBe(false);
  });

  test("accepts MAX_RUNS runs and a 100-character label", () => {
    const submission = {
      ...submissionOf(recorded),
      gpu: "x".repeat(100),
      runs: manyRuns(recorded.runs[0], MAX_RUNS),
    };
    expect(submissionSchema.safeParse(submission).success).toBe(true);
  });
});

describe("driverId", () => {
  test("names stock and custom drivers", () => {
    expect(driverId({ kind: "stock", version: "744.12" })).toBe("stock");
    expect(driverId({ kind: "custom", source: "purple-turnip", release: "v25.1.0" })).toBe(
      "purple-turnip@v25.1.0",
    );
  });
});

describe("driverIdParts", () => {
  test("splits a custom id at its first @, and reads stock and a bare source id", () => {
    expect(driverIdParts("stock")).toBeNull();
    expect(driverIdParts("purple-turnip@v25.1.0")).toEqual({
      source: "purple-turnip",
      release: "v25.1.0",
    });
    expect(driverIdParts("k11mch1@v1@rc")).toEqual({ source: "k11mch1", release: "v1@rc" });
    expect(driverIdParts("k11mch1")).toEqual({ source: "k11mch1", release: "" });
  });
});

describe("the app's typed session fixture", () => {
  test("is a valid submission", () => {
    const fixture: unknown = JSON.parse(
      readFileSync(new URL("../../fixtures/submission-typed.json", import.meta.url), "utf8"),
    );
    expect(submissionSchema.safeParse(fixture).success).toBe(true);
  });
});

describe("the app's recorded session fixture", () => {
  test("is a valid submission", () => {
    const fixture: unknown = JSON.parse(
      readFileSync(new URL("../../fixtures/submission-recorded.json", import.meta.url), "utf8"),
    );
    expect(submissionSchema.safeParse(fixture).success).toBe(true);
  });
});

describe("the app's fixture with settings it read", () => {
  test("is a valid submission", () => {
    const fixture: unknown = JSON.parse(
      readFileSync(
        new URL("../../fixtures/submission-read-settings.json", import.meta.url),
        "utf8",
      ),
    );
    expect(submissionSchema.safeParse(fixture).success).toBe(true);
  });
});

describe("the app's fixture for an app the catalog lacks", () => {
  const fixture = JSON.parse(
    readFileSync(new URL("../../fixtures/submission-other-app.json", import.meta.url), "utf8"),
  ) as { app: object };
  const withApp = (change: object) => ({ ...fixture, app: { ...fixture.app, ...change } });

  test("is a valid submission", () => {
    expect(submissionSchema.safeParse(fixture).success).toBe(true);
  });

  test.each([
    ["a package that isn't one", { package: "not a package" }],
    ["a package over 255 characters", { package: `org.${"a".repeat(252)}` }],
    ["a name with invisible characters", { name: "Vita\u202ENext" }],
    ["no libraries", { libraries: [] }],
    ["a library that isn't one of libadrenotools' hooks", { libraries: ["libadrenotools.so"] }],
    ["a library twice", { libraries: ["libhook_impl.so", "libhook_impl.so"] }],
    ["a field it doesn't know", { label: "Vita Next" }],
  ])("is refused with %s", (_name, change) => {
    expect(submissionSchema.safeParse(withApp(change)).success).toBe(false);
  });

  test("names an app only for the player other, and always for it", () => {
    const { app, ...withoutApp } = { ...fixture, app: fixture.app };
    const noApp = [{ ...withoutApp }, { ...withoutApp, app: null }];
    for (const session of noApp) {
      expect(submissionSchema.safeParse(session).success).toBe(false);
    }
    const catalogPlayer = { ...fixture, player: "eden-duo" };
    expect(submissionSchema.safeParse(catalogPlayer).success).toBe(false);
    expect(submissionSchema.safeParse({ ...withoutApp, player: "eden-duo" }).success).toBe(true);
    const stored = { submittedAt: "2026-12-01T10:00:00Z", status: "held" };
    const record = toRecord(submissionSchema.parse(fixture));
    expect(sessionRecordSchema.safeParse(record).success).toBe(true);
    expect(sessionRecordSchema.safeParse({ ...record, app }).success).toBe(true);
    expect(sessionRecordSchema.safeParse({ ...record, player: "eden-duo" }).success).toBe(false);
    expect(sessionSchema.safeParse({ ...record, ...stored }).success).toBe(true);
    expect(sessionSchema.safeParse({ ...record, ...stored, app: null }).success).toBe(false);
  });
});

const clusterTuneCaps = {
  tuner: { app: "clustertune", profile: "Medium Underclock" },
  cpu: [
    { firstCore: 0, maxKhz: 1_785_600, stockMaxKhz: 2_016_000 },
    { firstCore: 3, maxKhz: null, stockMaxKhz: 2_803_200 },
  ],
  gpu: { maxHz: 550_000_000, stockMaxHz: 680_000_000 },
};

describe("settings the app read", () => {
  const withSettings = (settings: Record<string, unknown>) => ({
    ...submissionOf(typed),
    ...settings,
  });

  test("accepts a submission without fan speed or clocks", () => {
    expect(submissionSchema.safeParse(submissionOf(typed)).success).toBe(true);
  });

  test("accepts clock caps read from ClusterTune", () => {
    const result = submissionSchema.safeParse(
      withSettings({ fanSpeedPercent: 55, clocks: clusterTuneCaps }),
    );
    expect(result.success).toBe(true);
  });

  test("accepts caps read from files", () => {
    const clocks = { tuner: null, cpu: clusterTuneCaps.cpu, gpu: null };
    expect(submissionSchema.safeParse(withSettings({ clocks })).success).toBe(true);
  });

  test("refuses a cluster named twice", () => {
    const [first] = clusterTuneCaps.cpu;
    const clocks = { ...clusterTuneCaps, cpu: [first, { ...first, maxKhz: null }] };
    expect(submissionSchema.safeParse(withSettings({ clocks })).success).toBe(false);
  });

  test("refuses clock caps missing a key", () => {
    const clocks = { cpu: clusterTuneCaps.cpu, gpu: clusterTuneCaps.gpu };
    expect(submissionSchema.safeParse(withSettings({ clocks })).success).toBe(false);
  });

  test.each([
    ["a CPU cap", { cpu: [{ firstCore: 0, maxKhz: 2_100_000, stockMaxKhz: 2_016_000 }] }],
    ["the GPU cap", { gpu: { maxHz: 700_000_000, stockMaxHz: 680_000_000 } }],
  ])("refuses %s above its stock maximum", (_name, cap) => {
    const clocks = { ...clusterTuneCaps, ...cap };
    expect(submissionSchema.safeParse(withSettings({ clocks })).success).toBe(false);
  });

  test.each([101, -1, 55.5])("refuses a fan speed of %s", (fanSpeedPercent) => {
    expect(submissionSchema.safeParse(withSettings({ fanSpeedPercent })).success).toBe(false);
  });
});

describe("underclocked", () => {
  const stock = {
    ...clusterTuneCaps,
    cpu: [{ firstCore: 0, maxKhz: 2_016_000, stockMaxKhz: 2_016_000 }],
    gpu: { maxHz: 680_000_000, stockMaxHz: 680_000_000 },
  };

  test("is true when a tuner caps a cluster or the GPU below stock", () => {
    expect(underclocked(clusterTuneCaps)).toBe(true);
    expect(underclocked({ ...stock, gpu: { maxHz: 1, stockMaxHz: 680_000_000 } })).toBe(true);
  });

  test("is false when every known cap is stock", () => {
    expect(underclocked(stock)).toBe(false);
  });

  test("is unknown without a tuner, without caps or with every cap unknown", () => {
    expect(underclocked({ ...clusterTuneCaps, tuner: null })).toBeNull();
    expect(underclocked(null)).toBeNull();
    expect(underclocked(undefined)).toBeNull();
    expect(
      underclocked({
        ...stock,
        cpu: [{ firstCore: 0, maxKhz: null, stockMaxKhz: 2_016_000 }],
        gpu: { maxHz: null, stockMaxHz: 680_000_000 },
      }),
    ).toBeNull();
  });
});
