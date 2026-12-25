import { PSEUDONYM_VECTORS } from "@muninn/shared/testing";
import { describe, expect, test } from "vitest";

import { buildDataset, devicePseudonym, publishedSessions, runsCsv } from "./publish.js";
import {
  device,
  EXPORTED_AT,
  recordedSession,
  runExport,
  testCatalog,
  testConfig,
  typedSession,
} from "./testing/fixtures.js";

const runs = [
  { driver: "stock", fps: 40 },
  { driver: "purple-turnip@v1", fps: 44 },
];

describe("devicePseudonym", () => {
  test("is a short, stable hex name that isn't the key", () => {
    const key = device(1);
    expect(devicePseudonym(key)).toMatch(/^[0-9a-f]{16}$/);
    expect(devicePseudonym(key)).toBe(devicePseudonym(key));
    expect(devicePseudonym(key)).not.toBe(key.slice(0, 16));
    expect(devicePseudonym(device(2))).not.toBe(devicePseudonym(key));
  });

  test.each(PSEUDONYM_VECTORS)(
    "names $deviceKey as $pseudonym, as the API does",
    ({ deviceKey, pseudonym }) => {
      expect(devicePseudonym(deviceKey)).toBe(pseudonym);
    },
  );
});

describe("publishedSessions", () => {
  test("publishes accepted sessions from visible devices, without device keys", () => {
    const sessions = [
      typedSession({ device: device(1), runs }),
      typedSession({ device: device(2), runs, status: "held" }),
      typedSession({ device: device(3), runs, status: "hidden" }),
      typedSession({ device: device(4), runs }),
    ];
    const published = publishedSessions(runExport(sessions, [device(4)]));
    expect(published).toHaveLength(1);
    expect(published[0]?.device).toBe(devicePseudonym(device(1)));
    const text = JSON.stringify(published);
    for (const number of [1, 2, 3, 4]) {
      expect(text).not.toContain(device(number));
    }
  });
});

describe("runsCsv", () => {
  test("writes one row per run, quoting where needed", () => {
    const session = {
      ...recordedSession({ device: device(1), runs }),
      playerVersion: '1.4.1, "hotfix"',
    };
    const lines = runsCsv(runExport([session]), testCatalog(), testConfig).split("\r\n");
    expect(lines[0]).toBe(
      "session,device,submitted_at,entry,thor_model,gpu_group,console,player,player_version,game,driver,target_fps,performance_mode,fan_setting,underclocked,glitches,average_fps,one_percent_low_fps,stutters_per_minute,run_score",
    );
    expect(lines).toHaveLength(4);
    expect(lines[3]).toBe("");
    const stock = lines[1] ?? "";
    expect(stock).toContain(`${session.id},${devicePseudonym(device(1))},`);
    expect(stock).toContain(
      ',thor-pro,adreno-740,switch,eden-duo,"1.4.1, ""hotfix""",alpha-quest,stock,60,performance,auto,,none,',
    );
  });

  test("keeps spreadsheets from reading text as a formula", () => {
    const cells = ["=1+1", "+1", "-1", "@SUM(A1)"].map((version) => {
      const session = { ...typedSession({ device: device(1), runs }), playerVersion: version };
      return runsCsv(runExport([session]), testCatalog(), testConfig).split("\r\n")[1] ?? "";
    });
    expect(cells[0]).toContain(",'=1+1,");
    expect(cells[1]).toContain(",'+1,");
    expect(cells[2]).toContain(",'-1,");
    expect(cells[3]).toContain(",'@SUM(A1),");
  });

  test("leaves empty cells for missing numbers and unknown models", () => {
    const session = typedSession({
      device: device(1),
      runs: [
        { driver: "stock", fps: 40 },
        { driver: "k11mch1@v2", fps: 0, glitches: "crashed" },
      ],
      thorModel: "thor-unknown",
    });
    const [, , crashed] = runsCsv(runExport([session]), testCatalog(), testConfig).split("\r\n");
    expect(crashed).toMatch(/,thor-unknown,,switch,/);
    expect(crashed).toMatch(/,k11mch1@v2,60,performance,auto,,crashed,0,,,$/);
  });

  test("says whether a tuning app underclocked the session", () => {
    const clocks = {
      tuner: { app: "clustertune", profile: "Medium Underclock" },
      cpu: [{ firstCore: 7, maxKhz: 2_592_000, stockMaxKhz: 3_187_200 }],
      gpu: null,
    };
    const session = { ...typedSession({ device: device(1), runs }), clocks };
    const [, row] = runsCsv(runExport([session]), testCatalog(), testConfig).split("\r\n");
    expect(row).toContain(",60,performance,auto,true,");
  });
});

describe("buildDataset", () => {
  test("publishes when an accepted stock run typed a near-zero frame rate", () => {
    const tiny = [
      { driver: "stock", fps: 1e-310 },
      { driver: "purple-turnip@v1", fps: 44 },
    ];
    const sessions = [1, 2, 3].map((number) =>
      typedSession({ device: device(number), runs: tiny }),
    );
    const dataset = buildDataset(
      runExport(sessions),
      testCatalog(),
      testConfig,
      new Date(EXPORTED_AT),
    );
    const driver = dataset.results
      .flatMap((result) => result.drivers)
      .find((summary) => summary.driver === "purple-turnip@v1");
    expect(Number.isFinite(driver?.percent)).toBe(true);
    expect(driver?.percent).toBeGreaterThan(0);
  });

  test("names maintainer devices by pseudonym, never by key", () => {
    const sessions = [1, 2, 3].map((number) => typedSession({ device: device(number), runs }));
    const config = { ...testConfig, maintainerDevices: [device(1)] };
    const dataset = buildDataset(runExport(sessions), testCatalog(), config, new Date(EXPORTED_AT));
    expect(dataset.config.maintainerDevices).toEqual([devicePseudonym(device(1))]);
    expect(JSON.stringify(dataset)).not.toContain(device(1));
  });
});
