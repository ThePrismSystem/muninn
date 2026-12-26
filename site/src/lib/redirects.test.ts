import { describe, expect, test } from "vitest";

import { loadSiteData } from "./data.js";
import { redirectsFile } from "./redirects.js";

const data = loadSiteData();

describe("redirectsFile", () => {
  const lines = redirectsFile(data).trimEnd().split("\n");

  test("sends the default group's address to the front page, with and without a slash", () => {
    expect(lines.slice(0, 2)).toEqual(["/adreno-740 / 301", "/adreno-740/ / 301"]);
  });

  test("sends each console's address to its games", () => {
    expect(lines).toContain("/adreno-650/switch /adreno-650/switch/games/ 301");
    expect(lines).toContain("/adreno-740/switch/ /adreno-740/switch/games/ 301");
    const consoles = new Set(data.dataset.results.map((r) => `${r.gpuGroup}/${r.console}`));
    expect(lines).toHaveLength(2 + consoles.size * 2);
  });

  test("lists only the default group when nothing is scored yet", () => {
    const empty = { ...data, dataset: { ...data.dataset, results: [] } };
    expect(redirectsFile(empty)).toBe("/adreno-740 / 301\n/adreno-740/ / 301\n");
  });
});
