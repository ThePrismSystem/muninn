import { existsSync, mkdtempSync, readFileSync, readdirSync, rmSync } from "node:fs";
import os from "node:os";
import path from "node:path";

import { build } from "astro";
import { parse } from "node-html-parser";
import { afterAll, beforeAll, describe, expect, test, vi } from "vitest";

import config from "../astro.config.js";
import { SAMPLE_DATA_DIR, loadSiteData } from "../src/lib/data.js";
import { percentText, plural } from "../src/lib/format.js";
import { driverName, paths, playerOf } from "../src/lib/names.js";

const BUILD_TIMEOUT = 180_000;
const outDirs: string[] = [];

async function buildWith(dataDir: string): Promise<string> {
  const outDir = mkdtempSync(path.join(os.tmpdir(), "muninn-site-"));
  outDirs.push(outDir);
  vi.stubEnv("MUNINN_DATA_DIR", dataDir);
  await build({ root: path.resolve("."), outDir, logLevel: "error" });
  vi.unstubAllEnvs();
  return outDir;
}

function htmlFiles(dir: string): string[] {
  return readdirSync(dir, { recursive: true, encoding: "utf8" })
    .filter((file) => file.endsWith(".html"))
    .map((file) => file.split(path.sep).join("/"))
    .sort();
}

function page(outDir: string, file: string) {
  return parse(readFileSync(path.join(outDir, file), "utf8"));
}

afterAll(() => {
  for (const dir of outDirs) {
    rmSync(dir, { recursive: true, force: true });
  }
});

describe("the site built from the sample", () => {
  const data = loadSiteData(SAMPLE_DATA_DIR);
  let outDir = "";

  beforeAll(async () => {
    outDir = await buildWith(SAMPLE_DATA_DIR);
  }, BUILD_TIMEOUT);

  test("opens on every player of the default group", () => {
    const home = page(outDir, "index.html");
    expect(home.querySelector("h1")?.text).toBe("Which GPU driver should your Thor use?");
    for (const result of data.dataset.results.filter((entry) => entry.gpuGroup === "adreno-740")) {
      expect(home.text).toContain(playerOf(result.player, data.catalog).name);
    }
  });

  test("gives each result a player page that names its answer", () => {
    for (const result of data.dataset.results) {
      const file = `${paths.player(result.gpuGroup, result.console, result.player).slice(1)}index.html`;
      const html = page(outDir, file);
      const title = html.querySelector('meta[property="og:title"]')?.getAttribute("content") ?? "";
      const { recommendation } = result;
      const answer =
        recommendation.kind === "driver"
          ? `use ${driverName(recommendation.driver, data.catalog).label}`
          : recommendation.kind === "stock"
            ? "stock is fine here"
            : "not ranked yet";
      expect(title).toContain(answer);
      expect(html.querySelector('link[rel="canonical"]')?.getAttribute("href")).toBe(
        new URL(paths.player(result.gpuGroup, result.console, result.player), config.site).href,
      );
    }
  });

  test("links the method from the header and the closing note, not again under the answer", () => {
    for (const result of data.dataset.results) {
      const player = paths.player(result.gpuGroup, result.console, result.player);
      const files = [player, ...result.games.map((entry) => `${player}${entry.game}/`)];
      for (const file of files) {
        const html = page(outDir, `${file.slice(1)}index.html`);
        const methodLinks = (scope: string) =>
          html.querySelectorAll(`${scope} a[href="${paths.method}"]`).length;
        expect(methodLinks("header nav"), file).toBe(1);
        expect(methodLinks(".readout"), file).toBe(0);
        expect(methodLinks(".note"), file).toBe(1);
      }
    }
  });

  test("lists a player's games even when no custom driver is ranked", () => {
    const unranked = data.dataset.results.filter(
      (result) => !result.drivers.some((entry) => entry.driver !== "stock" && entry.ranked),
    );
    expect(unranked.length).toBeGreaterThan(0);
    for (const result of unranked) {
      const player = paths.player(result.gpuGroup, result.console, result.player);
      const table = page(outDir, `${player.slice(1)}index.html`).querySelector(".by-game table");
      expect(table, player).not.toBeNull();
      for (const entry of result.games) {
        const href = paths.game(result.gpuGroup, result.console, result.player, entry.game);
        expect(table?.querySelector(`a[href="${href}"]`), href).not.toBeNull();
      }
    }
  });

  test("gives each game in a result its own page", () => {
    for (const result of data.dataset.results) {
      for (const entry of result.games) {
        const file = paths.game(result.gpuGroup, result.console, result.player, entry.game);
        expect(existsSync(path.join(outDir, file, "index.html")), file).toBe(true);
      }
    }
  });

  test("gives each console a list of its games, linked from the home page", () => {
    const consoles = new Set(
      data.dataset.results.map((entry) => paths.games(entry.gpuGroup, entry.console)),
    );
    const homes = ["index.html", "adreno-650/index.html"].flatMap((file) =>
      page(outDir, file)
        .querySelectorAll("a")
        .map((link) => link.getAttribute("href")),
    );
    for (const file of consoles) {
      expect(existsSync(path.join(outDir, file, "index.html")), file).toBe(true);
      expect(homes).toContain(file);
    }
  });

  test("gives each game a comparison that lists every player with it", () => {
    for (const result of data.dataset.results) {
      for (const entry of result.games) {
        const file = paths.compare(result.gpuGroup, result.console, entry.game);
        const html = page(outDir, `${file.slice(1)}index.html`);
        const own = paths.game(result.gpuGroup, result.console, result.player, entry.game);
        expect(html.querySelector(`main a[href="${own}"]`)?.text, file).toContain(
          playerOf(result.player, data.catalog).name,
        );
      }
    }
  });

  test("closes each top run under a line with its frame rate and driver", () => {
    const html = page(outDir, "adreno-740/switch/games/tears-of-the-kingdom/index.html");
    const runs = html.querySelectorAll("details");
    expect(runs.map((run) => run.hasAttribute("open"))).toEqual([false, false, false]);
    expect(runs[0]?.querySelector("summary")?.text.replace(/\s+/g, " ").trim()).toBe(
      "Top run in Asterwake 37.2 fps with Mr. Purple Turnip T22",
    );
    expect(runs[0]?.text).toContain("Medium Underclock");
  });

  test("explains gaps between players only where there are two or more", () => {
    const note = "Muninn doesn't record resolution";
    const text = (game: string) =>
      page(outDir, `adreno-740/switch/games/${game}/index.html`).text.replace(/\s+/g, " ");
    expect(text("tears-of-the-kingdom")).toContain(note);
    expect(text("xenoblade-chronicles-3")).not.toContain(note);
  });

  test("links a comparison to the method's part on comparing players", () => {
    const html = page(outDir, "adreno-740/switch/games/tears-of-the-kingdom/index.html");
    const link = html.querySelector(".players a[href^='/method/#']")?.getAttribute("href");
    expect(link).toBe("/method/#players");
    expect(page(outDir, "method/index.html").querySelector("#players")?.text).toBe(
      "Comparing players",
    );
  });

  test("links a player's game to the comparison when another player has it", () => {
    const links = (game: string) =>
      page(outDir, `adreno-740/switch/eden-duo/${game}/index.html`)
        .querySelectorAll("a")
        .map((link) => link.getAttribute("href"));
    expect(links("tears-of-the-kingdom")).toContain(
      "/adreno-740/switch/games/tears-of-the-kingdom/",
    );
    expect(links("xenoblade-chronicles-3")).not.toContain(
      "/adreno-740/switch/games/xenoblade-chronicles-3/",
    );
  });

  test("builds the method, data and missing pages", () => {
    for (const file of ["method/index.html", "data/index.html", "404.html"]) {
      expect(existsSync(path.join(outDir, file)), file).toBe(true);
    }
  });

  test("states the method with the dataset's own settings", () => {
    const text = page(outDir, "method/index.html").text;
    const { config: settings } = data.dataset;
    expect(text).toContain(`${String(settings.halfLifeDays)} days`);
    expect(text).toContain(percentText(settings.recommendMargin));
    expect(text).toContain(plural(settings.minDevices, "device"));
  });

  test("tags the data page's date as sample data", () => {
    expect(page(outDir, "data/index.html").querySelector(".stamp .sample")?.text).toBe(
      "Sample data",
    );
  });

  test("marks no group as the current page on pages outside the groups", () => {
    for (const file of ["method/index.html", "data/index.html", "404.html"]) {
      const current = page(outDir, file).querySelectorAll('nav.switch a[aria-current="page"]');
      expect(current, file).toHaveLength(0);
    }
  });

  test("links each published file from the data page", () => {
    const links = page(outDir, "data/index.html")
      .querySelectorAll("a")
      .map((link) => link.getAttribute("href"));
    for (const file of ["dataset.json", "runs.csv", "sessions.json", "catalog.json"]) {
      expect(links).toContain(`/data/${file}`);
    }
  });

  test("redirects the addresses that have no page", () => {
    const lines = readFileSync(path.join(outDir, "_redirects"), "utf8").split("\n");
    expect(lines).toContain("/adreno-740/ / 301");
    for (const result of data.dataset.results) {
      const games = paths.games(result.gpuGroup, result.console);
      expect(lines).toContain(`/${result.gpuGroup}/${result.console}/ ${games} 301`);
      expect(existsSync(path.join(outDir, games, "index.html")), games).toBe(true);
    }
  });

  test("serves every page with headers that allow no script", () => {
    const headers = readFileSync(path.join(outDir, "_headers"), "utf8");
    expect(headers).toMatch(/^\/\*$/m);
    expect(headers).toContain("script-src 'none'");
    expect(headers).toContain("X-Content-Type-Options: nosniff");
    expect(headers).toContain("Referrer-Policy: strict-origin-when-cross-origin");
  });

  test("ships every page with both theme colors and no script", () => {
    const files = htmlFiles(outDir);
    expect(files.length).toBeGreaterThan(data.dataset.results.length);
    for (const file of files) {
      const source = readFileSync(path.join(outDir, file), "utf8");
      expect(source, file).not.toContain("<script");
      const html = parse(source);
      const media = html
        .querySelectorAll('meta[name="theme-color"]')
        .map((meta) => meta.getAttribute("media"));
      expect(media, file).toEqual([
        "(prefers-color-scheme: dark)",
        "(prefers-color-scheme: light)",
      ]);
    }
  });
});

describe("the site built from an empty dataset", () => {
  let outDir = "";

  beforeAll(async () => {
    outDir = await buildWith(path.resolve("fixtures/empty"));
  }, BUILD_TIMEOUT);

  test("says no results are in yet and builds no result pages", () => {
    expect(page(outDir, "index.html").text).toContain("No results yet.");
    expect(htmlFiles(outDir)).toEqual([
      "404.html",
      "adreno-650/index.html",
      "data/index.html",
      "index.html",
      "method/index.html",
    ]);
  });
});
