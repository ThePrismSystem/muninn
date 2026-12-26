import { readFileSync } from "node:fs";

import { describe, expect, expectTypeOf, test } from "vitest";
import { z } from "zod";

import {
  deviceKey,
  devicePseudonym,
  label,
  type DeviceKey,
  type DevicePseudonym,
} from "./fields.js";

/** Text the app reads from the phone, and what it sends; the app's tests check the same cases. */
const { cases } = z
  .object({
    cases: z.array(z.object({ why: z.string(), read: z.string(), sent: z.string() })),
  })
  .parse(JSON.parse(readFileSync(new URL("../fixtures/labels.json", import.meta.url), "utf8")));

describe("label", () => {
  test.each(cases)("takes what the app sends when $why", ({ sent }) => {
    expect(label.safeParse(sent).success).toBe(true);
  });

  test("refuses emoji tag characters, which are invisible format characters", () => {
    expect(label.safeParse("Flag \u{1F3F4}\u{E0067}\u{E0062}\u{E007F}").success).toBe(false);
  });
});

describe("device keys and pseudonyms", () => {
  test("are distinct types, so a key can't be published as a pseudonym", () => {
    const key = deviceKey.parse("a".repeat(64));
    const pseudonym = devicePseudonym.parse("ffe054fe7ae0cb6d");
    expectTypeOf(key).not.toExtend<DevicePseudonym>();
    expectTypeOf(pseudonym).not.toExtend<DeviceKey>();
    expectTypeOf<string>().not.toExtend<DeviceKey>();
    expect(devicePseudonym.safeParse(key).success).toBe(false);
  });
});
