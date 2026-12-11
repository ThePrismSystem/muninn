import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { datasetSchema, gamesFileSchema, publishedCatalogSchema } from "@muninn/shared";
import { afterEach, describe, expect, test } from "vitest";

import { type CliDeps, main } from "./cli.js";
import { device, runExport, typedSession } from "./testing/fixtures.js";

const CATALOG = fileURLToPath(new URL("../../catalog", import.meta.url));
const CONFIG = fileURLToPath(new URL("../config.json", import.meta.url));
const PURPLE = "purple-turnip@v1";

const tempDirs: string[] = [];

afterEach(() => {
  for (const dir of tempDirs.splice(0)) {
    rmSync(dir, { recursive: true, force: true });
  }
});

function tempDir(): string {
  const dir = mkdtempSync(path.join(tmpdir(), "muninn-cli-"));
  tempDirs.push(dir);
  return dir;
}

function deps(): CliDeps & { readonly out: string[]; readonly errors: string[] } {
  const out: string[] = [];
  const errors: string[] = [];
  return {
    out,
    errors,
    fetcher: () => Promise.resolve({ ok: true, status: 200, json: () => Promise.resolve([]) }),
    env: {},
    now: () => new Date("2026-12-10T04:00:00.000Z"),
    stdout: (line) => out.push(line),
    stderr: (line) => errors.push(line),
  };
}

function readJson(file: string): unknown {
  return JSON.parse(readFileSync(file, "utf8"));
}

describe("main", () => {
  test("build writes the dataset, sessions, runs and catalog", async () => {
    const dir = tempDir();
    const sessions = [1, 2, 3].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 44 },
        ],
      }),
    );
    writeFileSync(path.join(dir, "export.json"), JSON.stringify(runExport(sessions)));
    writeFileSync(path.join(dir, "releases.json"), JSON.stringify({ "purple-turnip": [] }));
    const out = path.join(dir, "out");
    const io = deps();
    const code = await main(
      [
        "build",
        "--export",
        path.join(dir, "export.json"),
        "--catalog",
        CATALOG,
        "--config",
        CONFIG,
        "--releases",
        path.join(dir, "releases.json"),
        "--out",
        out,
      ],
      io,
    );
    expect(io.errors).toEqual([]);
    expect(code).toBe(0);
    for (const file of ["dataset.json", "sessions.json", "runs.csv", "catalog.json"]) {
      expect(existsSync(path.join(out, file))).toBe(true);
    }
    const dataset = datasetSchema.parse(readJson(path.join(out, "dataset.json")));
    expect(dataset.generatedAt).toBe("2026-12-10T04:00:00.000Z");
    expect(dataset.results[0]?.recommendation).toEqual({ kind: "driver", driver: PURPLE });
    const catalog = publishedCatalogSchema.parse(readJson(path.join(out, "catalog.json")));
    expect(catalog.releases).toEqual({ "purple-turnip": [] });
    expect(readFileSync(path.join(out, "sessions.json"), "utf8")).not.toContain(device(1));
  });

  test("releases writes what discovery finds", async () => {
    const dir = tempDir();
    const io = deps();
    const out = path.join(dir, "releases.json");
    expect(await main(["releases", "--catalog", CATALOG, "--out", out], io)).toBe(0);
    const releases = readJson(out);
    expect(Object.keys(releases as object)).toContain("purple-turnip");
  });

  test("games writes a games file from a DAT", async () => {
    const dir = tempDir();
    writeFileSync(
      path.join(dir, "test.dat"),
      '<datafile><game name="Alpha Quest (USA)"></game></datafile>',
    );
    const out = path.join(dir, "games.json");
    const code = await main(
      ["games", "--dat", path.join(dir, "test.dat"), "--source", "No-Intro: Test", "--out", out],
      deps(),
    );
    expect(code).toBe(0);
    expect(gamesFileSchema.parse(readJson(out))).toEqual({
      source: "No-Intro: Test",
      games: [{ id: "alpha-quest", title: "Alpha Quest" }],
    });
  });

  test("games reads a GameTDB database too", async () => {
    const dir = tempDir();
    writeFileSync(
      path.join(dir, "switchtdb.xml"),
      '<datafile><game name="Alpha (EN)"><locale lang="EN"><title>Alpha</title></locale></game></datafile>',
    );
    const out = path.join(dir, "games.json");
    const code = await main(
      ["games", "--gametdb", path.join(dir, "switchtdb.xml"), "--source", "GameTDB", "--out", out],
      deps(),
    );
    expect(code).toBe(0);
    expect(gamesFileSchema.parse(readJson(out)).games).toEqual([{ id: "alpha", title: "Alpha" }]);
  });

  test("games takes exactly one of --dat and --gametdb", async () => {
    const io = deps();
    const both = [
      "games",
      "--dat",
      "a.dat",
      "--gametdb",
      "b.xml",
      "--source",
      "x",
      "--out",
      "c.json",
    ];
    expect(await main(both, io)).toBe(2);
    expect(await main(["games", "--source", "x", "--out", "c.json"], io)).toBe(2);
    expect(io.errors.join("\n")).toContain("exactly one of --dat and --gametdb");
  });

  test("an unknown command or option is a usage error", async () => {
    const io = deps();
    expect(await main(["publish"], io)).toBe(2);
    expect(await main([], io)).toBe(2);
    expect(await main(["games", "--dat"], io)).toBe(2);
    expect(await main(["games", "--color", "red"], io)).toBe(2);
    expect(await main(["releases", "--out", "releases.json"], io)).toBe(2);
    expect(io.errors.join("\n")).toContain("--catalog is required");
    expect(io.errors.join("\n")).toContain("Usage");
  });

  test("a missing export file fails naming it", async () => {
    const dir = tempDir();
    const io = deps();
    const missing = path.join(dir, "missing-export.json");
    const code = await main(
      [
        "build",
        "--export",
        missing,
        "--catalog",
        CATALOG,
        "--config",
        CONFIG,
        "--releases",
        missing,
        "--out",
        dir,
      ],
      io,
    );
    expect(code).toBe(1);
    expect(io.errors.join("\n")).toContain("missing-export.json");
  });
});
