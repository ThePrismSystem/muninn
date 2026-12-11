import { describe, expect, test } from "vitest";

import { testBundle } from "../test/fixtures.js";

describe("workerBundle", () => {
  test("maps each Thor model to its GPU group", () => {
    expect(testBundle.thorModels).toEqual({ "thor-pro": "adreno-740", "thor-lite": "adreno-650" });
  });

  test("lists a native port as a game of each console it lists, after the console's games", () => {
    expect(testBundle.games).toEqual({
      switch: ["alpha-quest", "peanuts-native"],
      "3ds": ["beta-saga"],
    });
  });

  test("says which players take Vulkan and custom drivers", () => {
    expect(testBundle.players["eden-duo"]).toEqual({
      kind: "emulator",
      consoles: ["switch"],
      vulkan: true,
      customDrivers: true,
    });
    expect(testBundle.players["gl-only"]).toMatchObject({ vulkan: false, customDrivers: false });
    expect(testBundle.players["peanuts-native"]?.kind).toBe("native-port");
  });

  test("keeps the driver sources and the scoring settings the hold check needs", () => {
    expect(testBundle.driverSources).toEqual(["purple-turnip", "k11mch1"]);
    expect(testBundle.runScoreWeights).toEqual({ average: 0.5, onePercentLow: 0.5 });
    expect(testBundle.minDevices).toBe(3);
  });
});
