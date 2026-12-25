import { datasetSchema, type PlayerResult } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import { devicePseudonym } from "./public-session.js";
import { buildResults, droppedModels } from "./results.js";
import {
  device,
  EXPORTED_AT,
  recordedSession,
  runExport,
  testCatalog,
  testConfig,
  typedSession,
  type RunSpec,
} from "./testing/fixtures.js";

import type { Session } from "@muninn/shared";

const PURPLE = "purple-turnip@v1";
const K11 = "k11mch1@v2";
const WHITE = "whitebelyash-turnip-ci@v3";

/** The same comparison from devices 1..count. */
function fromDevices(count: number, runs: readonly RunSpec[], game?: string): Session[] {
  return Array.from({ length: count }, (_, index) =>
    typedSession({ device: device(index + 1), runs, ...(game === undefined ? {} : { game }) }),
  );
}

function only(sessions: readonly Session[], config = testConfig): PlayerResult {
  const results = buildResults(runExport(sessions), testCatalog(), config);
  expect(results).toHaveLength(1);
  const [result] = results;
  if (result === undefined) {
    throw new Error("no result");
  }
  return result;
}

function gameDriver(result: PlayerResult, driver: string, game = "alpha-quest") {
  return result.games
    .find((entry) => entry.game === game)
    ?.drivers.find((entry) => entry.driver === driver);
}

const tenPercent = [
  { driver: "stock", fps: 40 },
  { driver: PURPLE, fps: 44 },
];

describe("buildResults", () => {
  test("ranks and recommends a driver three devices agree on", () => {
    const result = only(fromDevices(3, tenPercent));
    expect(result).toMatchObject({ gpuGroup: "adreno-740", console: "switch", player: "eden-duo" });
    expect(gameDriver(result, PURPLE)).toMatchObject({
      ranked: true,
      devices: 3,
      models: ["thor-pro"],
    });
    expect(gameDriver(result, PURPLE)?.percent).toBeCloseTo(0.1, 10);
    expect(result.recommendation).toEqual({ kind: "driver", driver: PURPLE });
    expect(result.drivers.map((summary) => summary.driver)).toEqual([PURPLE, "stock"]);
  });

  test("lists but doesn't rank a driver short of three devices", () => {
    const result = only(fromDevices(2, tenPercent));
    expect(gameDriver(result, PURPLE)).toMatchObject({
      ranked: false,
      devices: 2,
      maintainerTested: false,
    });
    expect(result.recommendation).toEqual({ kind: "none" });
  });

  test("ranks the maintainer's combinations right away", () => {
    const result = only(fromDevices(2, tenPercent), {
      ...testConfig,
      maintainerDevices: [devicePseudonym(device(1))],
    });
    expect(gameDriver(result, PURPLE)).toMatchObject({ ranked: true, maintainerTested: true });
    expect(result.recommendation).toEqual({ kind: "driver", driver: PURPLE });
  });

  test("says stock is fine when nothing beats it by 3%", () => {
    const result = only(
      fromDevices(3, [
        { driver: "stock", fps: 50 },
        { driver: K11, fps: 51 },
      ]),
    );
    expect(gameDriver(result, K11)?.ranked).toBe(true);
    expect(result.recommendation).toEqual({ kind: "stock" });
  });

  test("anotherGpusDriver", () => {
    const result = only(
      fromDevices(3, [
        { driver: "stock", fps: 40 },
        { driver: WHITE, fps: 52 },
      ]),
    );
    expect(gameDriver(result, WHITE)).toMatchObject({ forThisGpu: false, ranked: false });
    expect(result.drivers.find((summary) => summary.driver === WHITE)).toMatchObject({
      forThisGpu: false,
      ranked: false,
    });
    expect(result.recommendation).toEqual({ kind: "none" });
  });

  test("crashedRunsCountButNeverCompare", () => {
    const crashes = [1, 2].map((number) =>
      recordedSession({
        device: device(number),
        game: "beta-racer",
        runs: [
          { driver: "stock", fps: 30 },
          { driver: PURPLE, fps: 0, glitches: "crashed" },
        ],
      }),
    );
    const result = only([
      ...fromDevices(3, [
        { driver: "stock", fps: 40 },
        { driver: PURPLE, fps: 48 },
      ]),
      ...crashes,
    ]);
    const crashed = gameDriver(result, PURPLE, "beta-racer");
    expect(crashed).toMatchObject({ flagged: true, devices: 2, percent: null, averageFps: null });
    expect(JSON.stringify(result)).not.toMatch(/NaN|Infinity|null,"ranked":true/);
    expect(result.drivers.find((summary) => summary.driver === PURPLE)?.flaggedGames).toEqual([
      "beta-racer",
    ]);
    expect(result.recommendation).toEqual({ kind: "stock" });
  });

  test("one maintainer report of major glitches flags a driver", () => {
    const sessions = [
      typedSession({
        device: device(1),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 44, glitches: "major" },
        ],
      }),
      ...[2, 3].map((number) => typedSession({ device: device(number), runs: tenPercent })),
    ];
    const fromMaintainer = only(sessions, {
      ...testConfig,
      maintainerDevices: [devicePseudonym(device(1))],
    });
    expect(gameDriver(fromMaintainer, PURPLE)?.flagged).toBe(true);
    expect(fromMaintainer.recommendation).toEqual({ kind: "stock" });
    const fromAnyone = only(sessions);
    expect(gameDriver(fromAnyone, PURPLE)?.flagged).toBe(false);
    expect(fromAnyone.recommendation).toEqual({ kind: "driver", driver: PURPLE });
  });

  test("counts minor glitches as a note only", () => {
    const result = only(
      fromDevices(3, [
        { driver: "stock", fps: 40 },
        { driver: PURPLE, fps: 44, glitches: "minor" },
      ]),
    );
    expect(gameDriver(result, PURPLE)).toMatchObject({ flagged: false, minorGlitchDevices: 3 });
    expect(result.recommendation).toEqual({ kind: "driver", driver: PURPLE });
  });

  test("leaves out held and hidden sessions and hidden devices", () => {
    const base = fromDevices(3, tenPercent);
    const wild = [
      { driver: "stock", fps: 10 },
      { driver: PURPLE, fps: 60 },
    ];
    const extra = [
      typedSession({ device: device(1), runs: wild, status: "held" }),
      typedSession({ device: device(2), runs: wild, status: "hidden" }),
      typedSession({ device: device(9), runs: wild }),
      typedSession({ device: device(1), runs: wild, thorModel: "thor-unknown" }),
    ];
    const withExtra = buildResults(
      runExport([...base, ...extra], [device(9)]),
      testCatalog(),
      testConfig,
    );
    expect(withExtra).toEqual(buildResults(runExport(base), testCatalog(), testConfig));
  });

  test("labels typed-only data unverified", () => {
    const typed = only(fromDevices(3, tenPercent));
    expect(gameDriver(typed, PURPLE)?.unverified).toBe(true);
    const recorded = only(
      [1, 2, 3].map((number) => recordedSession({ device: device(number), runs: tenPercent })),
    );
    expect(gameDriver(recorded, PURPLE)).toMatchObject({ unverified: false, stuttersPerMinute: 0 });
    expect(gameDriver(recorded, PURPLE)?.averageFps).toBeCloseTo(44, 1);
  });

  test("the general score is the geometric mean across ranked games", () => {
    const result = only([
      ...fromDevices(3, tenPercent),
      ...fromDevices(
        3,
        [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 48.4 },
        ],
        "beta-racer",
      ),
    ]);
    const summary = result.drivers.find((entry) => entry.driver === PURPLE);
    expect(summary?.games).toBe(2);
    expect(summary?.percent).toBeCloseTo(Math.sqrt(1.1 * 1.21) - 1, 10);
  });

  test("ranksOnlyWhatThreeDevicesLinkToStock", () => {
    const sessions = [
      typedSession({
        device: device(1),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 60 },
        ],
      }),
      ...[2, 3].map((number) =>
        typedSession({
          device: device(number),
          runs: [
            { driver: PURPLE, fps: 50 },
            { driver: K11, fps: 40 },
          ],
        }),
      ),
    ];
    const result = only(sessions);
    expect(gameDriver(result, PURPLE)).toMatchObject({ devices: 3, ranked: false });
    expect(result.recommendation).toEqual({ kind: "none" });
    const fromMaintainer = only(sessions, {
      ...testConfig,
      maintainerDevices: [devicePseudonym(device(1))],
    });
    expect(gameDriver(fromMaintainer, PURPLE)?.ranked).toBe(true);
  });

  test("has no answer until a custom driver is ranked", () => {
    const result = only(
      [PURPLE, K11, "k11mch1@v3"].map((driver, index) =>
        typedSession({
          device: device(index + 1),
          runs: [
            { driver: "stock", fps: 40 },
            { driver, fps: 60 },
          ],
        }),
      ),
    );
    expect(gameDriver(result, "stock")?.ranked).toBe(true);
    expect(gameDriver(result, PURPLE)?.ranked).toBe(false);
    expect(result.recommendation).toEqual({ kind: "none" });
  });

  test("the recommended driver leads the list", () => {
    const result = only(
      [1, 2, 3].map((number) =>
        typedSession({
          device: device(number),
          runs: [
            { driver: "stock", fps: 40 },
            { driver: PURPLE, fps: 44 },
            { driver: K11, fps: 52, glitches: number === 3 ? "none" : "major" },
          ],
        }),
      ),
    );
    expect(result.recommendation).toEqual({ kind: "driver", driver: PURPLE });
    expect(result.drivers.map((summary) => summary.driver)).toEqual([PURPLE, K11, "stock"]);
  });

  test("publishes each player's top run for each game", () => {
    const sessions = [
      ...fromDevices(3, tenPercent),
      ...fromDevices(
        3,
        [
          { driver: "stock", fps: 50 },
          { driver: K11, fps: 52 },
        ],
        "beta-quest",
      ),
    ];
    const topRuns = only(sessions).games.map((entry) => [entry.game, entry.topRun]);
    expect(topRuns).toMatchObject([
      ["alpha-quest", { driver: PURPLE, averageFps: 44 }],
      ["beta-quest", { driver: K11, averageFps: 52 }],
    ]);
  });

  test("leaves held sessions and hidden devices out of the top run", () => {
    const wild = [
      { driver: "stock", fps: 40 },
      { driver: K11, fps: 119 },
    ];
    const sessions = [
      ...fromDevices(3, tenPercent),
      typedSession({ device: device(4), runs: wild, status: "held" }),
      typedSession({ device: device(5), runs: wild }),
    ];
    const [result] = buildResults(runExport(sessions, [device(5)]), testCatalog(), testConfig);
    expect(result?.games[0]?.topRun).toMatchObject({ driver: PURPLE, averageFps: 44 });
  });

  test("takes the top run only from the drivers ranked for the game", () => {
    const scripted = typedSession({
      device: device(4),
      runs: [
        { driver: "stock", fps: 40 },
        { driver: K11, fps: 119 },
      ],
    });
    const ranked = only([...fromDevices(3, tenPercent), scripted]);
    expect(ranked.games[0]?.topRun).toMatchObject({ driver: PURPLE, averageFps: 44 });
    expect(only(fromDevices(2, tenPercent)).games[0]?.topRun).toBeNull();
  });

  test("speed figures give each device one vote", () => {
    const busy = Array.from({ length: 5 }, () =>
      typedSession({
        device: device(1),
        runs: [
          { driver: "stock", fps: 30 },
          { driver: PURPLE, fps: 30 },
        ],
      }),
    );
    const quiet = [2, 3].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 60 },
          { driver: PURPLE, fps: 60 },
        ],
      }),
    );
    expect(gameDriver(only([...busy, ...quiet]), PURPLE)?.averageFps).toBe(60);
  });

  test("the results fit the dataset schema", () => {
    const results = buildResults(runExport(fromDevices(3, tenPercent)), testCatalog(), testConfig);
    const dataset = {
      formatVersion: 1,
      generatedAt: EXPORTED_AT,
      license: "CC-BY-4.0",
      config: testConfig,
      results,
    };
    expect(datasetSchema.safeParse(dataset).success).toBe(true);
  });
});

describe("droppedModels", () => {
  test("counts the scored sessions on each Thor model the catalog doesn't list", () => {
    const on = (number: number, thorModel: string, status?: "held") =>
      typedSession({
        device: device(number),
        runs: tenPercent,
        thorModel,
        ...(status === undefined ? {} : { status }),
      });
    const sessions = [
      on(1, "thor-pro"),
      on(2, "thor-gone"),
      on(3, "thor-gone"),
      on(4, "thor-gone", "held"),
      on(5, "thor-gone"),
      on(6, "thor-older"),
    ];
    expect(droppedModels(runExport(sessions, [device(5)]), testCatalog())).toEqual([
      { thorModel: "thor-gone", sessions: 2 },
      { thorModel: "thor-older", sessions: 1 },
    ]);
  });
});
