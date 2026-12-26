import { describe, expect, test } from "vitest";

import {
  formatDate,
  formatDelta,
  formatNumber,
  formatUpdated,
  percentText,
  plural,
} from "./format.js";

describe("formatDelta", () => {
  test("signs a lead and marks it ahead", () => {
    expect(formatDelta(0.142, 1)).toEqual({ text: "+14.2%", trend: "ahead" });
    expect(formatDelta(0.18, 0)).toEqual({ text: "+18%", trend: "ahead" });
  });

  test("uses a true minus for a deficit", () => {
    expect(formatDelta(-0.018, 1)).toEqual({ text: "−1.8%", trend: "behind" });
  });

  test("shows anything that rounds to zero as even, without a sign", () => {
    expect(formatDelta(0.0004, 1)).toEqual({ text: "0.0%", trend: "even" });
    expect(formatDelta(-0.0004, 1)).toEqual({ text: "0.0%", trend: "even" });
    expect(formatDelta(0.004, 0)).toEqual({ text: "0%", trend: "even" });
  });
});

describe("formatNumber", () => {
  test("rounds a measured number and says n/a for none", () => {
    expect(formatNumber(58.24, 1)).toBe("58.2");
    expect(formatNumber(null, 1)).toBe("n/a");
  });
});

describe("formatUpdated", () => {
  test("gives the UTC date and time of the build, so a stale build shows its age", () => {
    expect(formatUpdated("2026-12-11T03:07:00.000Z")).toBe("updated 11 Dec 2026, 03:07 UTC");
    expect(formatUpdated("2027-01-02T23:59:00.000Z")).toBe("updated 2 Jan 2027, 23:59 UTC");
  });
});

describe("formatDate", () => {
  test("gives the UTC day", () => {
    expect(formatDate("2026-12-10T23:59:00.000Z")).toBe("10 Dec 2026");
  });
});

describe("plural and percentText", () => {
  test("count words and fractions the way the copy reads", () => {
    expect(plural(1, "device")).toBe("1\u00A0device");
    expect(plural(7, "device")).toBe("7\u00A0devices");
    expect(plural(2, "more device")).toBe("2\u00A0more devices");
    expect(percentText(0.03)).toBe("3%");
  });
});
