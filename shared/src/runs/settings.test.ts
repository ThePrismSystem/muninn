import { readFileSync } from "node:fs";

import { describe, expect, test } from "vitest";

import { CUSTOM_FAN, FAN_SETTINGS, PERFORMANCE_MODES, publishedVersion } from "./settings.js";

describe("AYN's menu names", () => {
  test("match the app's, through the fixture both check", () => {
    const fixture = JSON.parse(
      readFileSync(new URL("../../fixtures/ayn-settings.json", import.meta.url), "utf8"),
    ) as {
      performanceModes: Record<string, string>;
      fanSettings: Record<string, string>;
      customFan: string;
    };
    expect(Object.values(fixture.performanceModes)).toEqual(PERFORMANCE_MODES);
    expect(Object.values(fixture.fanSettings)).toEqual(FAN_SETTINGS);
    expect(fixture.customFan).toBe(CUSTOM_FAN);
  });
});

describe("publishedVersion", () => {
  test.each([
    "1.4.1",
    "v0.0.4-rc3",
    "2122.1",
    "2512-123",
    "0.2.0",
    "12",
    "0.6.7+f394f5d94.11916",
    "1.0-Beta.2",
  ])("takes %s", (version) => {
    expect(publishedVersion.safeParse(version).success).toBe(true);
  });

  test.each([
    ["words", "best emulator ever"],
    ["a version followed by words", "1.0 visit example.com"],
    ["words joined to a version", "1-visit-evil-example.com"],
    ["a web address after a version", "1.example.com"],
    ["a commit id that starts with a letter", "a1b2c3d"],
    ["markup", "1.0<b>"],
    ["33 characters", `1.${"0".repeat(31)}`],
    ["nothing", ""],
  ])("refuses %s", (_name, version) => {
    expect(publishedVersion.safeParse(version).success).toBe(false);
  });
});
