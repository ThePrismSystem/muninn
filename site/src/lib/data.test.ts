import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";

import { afterEach, describe, expect, test, vi } from "vitest";

import { loadSiteData, SAMPLE_DATA_DIR } from "./data.js";

const EMPTY_DIR = path.resolve("fixtures/empty");
const dirs: string[] = [];

afterEach(() => {
  vi.unstubAllEnvs();
  for (const dir of dirs.splice(0)) {
    rmSync(dir, { recursive: true, force: true });
  }
});

describe("loadSiteData", () => {
  test("reads each directory once", () => {
    expect(loadSiteData(SAMPLE_DATA_DIR)).toBe(loadSiteData(SAMPLE_DATA_DIR));
  });

  test("reads the sample data when MUNINN_DATA_DIR isn't set", () => {
    vi.stubEnv("MUNINN_DATA_DIR", "");
    const data = loadSiteData();
    expect(data.sample).toBe(true);
    expect(SAMPLE_DATA_DIR).toBe(path.resolve("fixtures/sample"));
    expect(data.dataset.results).toHaveLength(7);
    expect(data.catalog.players.map((player) => player.id)).toContain("dolphin");
  });

  test("reads the directory MUNINN_DATA_DIR names", () => {
    vi.stubEnv("MUNINN_DATA_DIR", EMPTY_DIR);
    const data = loadSiteData();
    expect(data.sample).toBe(false);
    expect(data.dataset.results).toEqual([]);
  });

  test("names the file that breaks its schema", () => {
    const dir = mkdtempSync(path.join(tmpdir(), "muninn-site-"));
    dirs.push(dir);
    writeFileSync(path.join(dir, "dataset.json"), JSON.stringify({ formatVersion: 2 }));
    writeFileSync(path.join(dir, "catalog.json"), "{}");
    expect(() => loadSiteData(dir)).toThrow(/dataset\.json/);
  });

  test("names a directory that isn't there", () => {
    const dir = path.join(tmpdir(), `muninn-site-missing-${String(Date.now())}`);
    expect(() => loadSiteData(dir)).toThrow(dir);
  });
});
