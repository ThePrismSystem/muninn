import { cpSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { afterEach, describe, expect, test } from "vitest";

import { loadCatalog } from "./load.js";
import { CatalogError, type CatalogIssue } from "./validate.js";

const committedCatalog = fileURLToPath(new URL("../../../catalog", import.meta.url));

const tempDirs: string[] = [];

afterEach(() => {
  for (const dir of tempDirs.splice(0)) {
    rmSync(dir, { recursive: true, force: true });
  }
});

/** A copy of the committed catalog that a test can break. */
function catalogCopy(): string {
  const dir = mkdtempSync(path.join(tmpdir(), "muninn-catalog-"));
  tempDirs.push(dir);
  cpSync(committedCatalog, dir, { recursive: true });
  return dir;
}

function dirWithout(fileName: string): string {
  const dir = catalogCopy();
  rmSync(path.join(dir, fileName));
  return dir;
}

function issuesFrom(load: () => unknown): readonly CatalogIssue[] {
  try {
    load();
  } catch (error) {
    if (error instanceof CatalogError) {
      return error.issues;
    }
    throw error;
  }
  throw new Error("expected a CatalogError");
}

describe("loadCatalog", () => {
  test("loads the committed catalog", () => {
    const catalog = loadCatalog(committedCatalog);
    expect(catalog.thorModels.map((model) => [model.id, model.gpuGroup])).toEqual([
      ["thor-base", "adreno-740"],
      ["thor-pro", "adreno-740"],
      ["thor-max", "adreno-740"],
      ["thor-lite", "adreno-650"],
    ]);
    expect(catalog.driverSources).toHaveLength(10);
    expect(catalog.games.some((game) => game.id === "peanuts-native")).toBe(false);
  });

  test("gives every console in the committed catalog a games list", () => {
    const catalog = loadCatalog(committedCatalog);
    const withGames = new Set(catalog.games.map((game) => game.console));
    expect(catalog.consoles.filter((entry) => !withGames.has(entry.id))).toEqual([]);
  });

  test("lists every catalogued player in order", () => {
    expect(loadCatalog(committedCatalog).players.map((player) => player.id)).toEqual([
      "eden-duo",
      "eden",
      "azahar",
      "peanuts-native",
      "asterwake",
      "banana-native",
      "cherry-native",
      "3decker-nx",
      "azahar-rf",
      "pocket-native",
      "watermelonds",
      "cemu",
      "dolphin",
      "dolphincs",
      "aps3e",
      "armsx3",
      "rpcsx",
      "nethersx2",
      "armsx2",
      "duckstation",
      "armsx1",
      "retroarch",
      "vita3k",
      "vita3k-plus",
      "ppsspp",
      "ppsspp-duo",
      "xendroid",
      "ax360e",
      "x360-mobile",
      "xendroid-plus",
      "hakux",
    ]);
  });

  test("tells aPS3e owners to turn the custom driver off for a stock run", () => {
    const aps3e = loadCatalog(committedCatalog).players.find((player) => player.id === "aps3e");
    expect(aps3e?.customDrivers?.steps.join(" ")).toContain("turn it off for the stock driver");
  });

  test("names a games file that isn't valid JSON", () => {
    const dir = catalogCopy();
    writeFileSync(path.join(dir, "games", "switch.json"), "{");
    expect(issuesFrom(() => loadCatalog(dir))).toEqual([
      { path: "games/switch.json", message: expect.stringContaining("not valid JSON") },
    ]);
  });

  test("loads a catalog without a games folder", () => {
    const dir = catalogCopy();
    rmSync(path.join(dir, "games"), { recursive: true });
    expect(loadCatalog(dir).games).toEqual([]);
  });

  test("names the file that isn't valid JSON", () => {
    const dir = catalogCopy();
    writeFileSync(path.join(dir, "players.json"), "{");
    expect(issuesFrom(() => loadCatalog(dir))).toEqual([
      { path: "players.json", message: expect.stringContaining("not valid JSON") },
    ]);
  });

  test("names a missing file", () => {
    expect(issuesFrom(() => loadCatalog(dirWithout("consoles.json")))[0]?.path).toBe(
      "consoles.json",
    );
  });
});
