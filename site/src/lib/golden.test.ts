import { fileURLToPath } from "node:url";

import { GPU_GROUPS } from "@muninn/shared";
import { expect, test } from "vitest";

import { compareView, comparedConsoles, comparisons, gameChoices } from "./compare.js";
import { SAMPLE_DATA_DIR, loadSiteData } from "./data.js";
import { formatDelta, formatNumber, percentText, plural } from "./format.js";
import { PAD, deltaGraph } from "./graph.js";
import {
  compareTitles,
  consoleName,
  driverName,
  gameTitle,
  gpuName,
  groupLabel,
  playerOf,
} from "./names.js";
import { gameView, homeView, playerView } from "./view.js";

// The app's Kotlin ports of these modules read the files written here, so both sides give the
// sample the same output. Run `pnpm --filter @muninn/site exec vitest run -u` after changing a
// module on purpose, then change the app to match.

const data = loadSiteData(SAMPLE_DATA_DIR);
const GOLDEN = new URL("../../../shared/fixtures/golden/", import.meta.url);

/** Links and page metadata the app has no use for. */
const SITE_ONLY = new Set([
  "href",
  "gamesHref",
  "consoleHref",
  "playerHref",
  "compareHref",
  "preview",
  "groupLinks",
]);

function stripped(value: unknown): unknown {
  if (Array.isArray(value)) {
    return value.map(stripped);
  }
  if (value !== null && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value)
        .filter(([key]) => !SITE_ONLY.has(key))
        .map(([key, entry]) => [key, stripped(entry)]),
    );
  }
  return value;
}

function pick<T extends object, K extends keyof T>(value: T, keys: readonly K[]): Pick<T, K> {
  return Object.fromEntries(keys.map((key) => [key, value[key]])) as Pick<T, K>;
}

async function golden(name: string, value: unknown): Promise<void> {
  const file = fileURLToPath(new URL(`${name}.json`, GOLDEN));
  await expect(`${JSON.stringify(stripped(value), null, 2)}\n`).toMatchFileSnapshot(file);
}

const PERCENTS = [
  0, 0.142, -0.018, 0.0004, -0.0004, 0.00049, -0.00051, 0.005, 0.0149, 0.145, 1.2345,
];
const NUMBERS = [null, 0, 0.05, 1.25, 1.35, 2.5, 34.45, 34.55, 1234.5678];
const COUNTS: readonly [number, string][] = [
  [0, "device"],
  [1, "device"],
  [2, "device"],
  [1, "more device"],
  [3, "more device"],
  [2, "game"],
];
const FRACTIONS = [0, 0.03, 0.125, 0.155, 0.5, 1];
const TITLES = ["Zelda", "Café Rush", "Metroid Prime: Remastered", "cafe rush", "Animal Crossing"];

test("format numbers, leads and counts the way the app does", async () => {
  await golden("format", {
    deltas: PERCENTS.flatMap((percent) =>
      ([0, 1] as const).map((digits) => ({ percent, digits, delta: formatDelta(percent, digits) })),
    ),
    numbers: NUMBERS.flatMap((value) =>
      [0, 1].map((digits) => ({ value, digits, text: formatNumber(value, digits) })),
    ),
    plurals: COUNTS.map(([count, word]) => ({ count, word, text: plural(count, word) })),
    percents: FRACTIONS.map((fraction) => ({ fraction, text: percentText(fraction) })),
    titles: { titles: TITLES, sorted: [...TITLES].sort(compareTitles) },
  });
});

test("name drivers, consoles, players, games and groups the way the app does", async () => {
  const { catalog, dataset } = data;
  const drivers = new Set(["stock", "k11mch1", "ghost@1", "weab-chan-turnip-ci@r5"]);
  for (const result of dataset.results) {
    for (const entry of result.drivers) {
      drivers.add(entry.driver);
    }
  }
  await golden("names", {
    drivers: [...drivers].map((id) => ({ id, name: driverName(id, catalog) })),
    consoles: [...catalog.consoles.map((entry) => entry.id), "n64"].map((id) => ({
      id,
      name: consoleName(id, catalog),
    })),
    players: [...catalog.players.map((entry) => entry.id), "mupen"].map((id) => ({
      id,
      name: playerOf(id, catalog),
    })),
    games: [...catalog.games, { console: "wii", id: "mystery" }].map(({ console, id }) => ({
      console,
      id,
      title: gameTitle(console, id, catalog),
    })),
    groups: GPU_GROUPS.map((group) => ({
      group,
      label: groupLabel(group, catalog),
      gpu: gpuName(group, catalog),
    })),
  });
});

test("compare each game's players the way the app does", async () => {
  await golden("compare", {
    views: comparisons(data).map(({ group, console, game }) => {
      const view = compareView(data, group, console, game);
      return {
        group,
        console,
        game,
        view: view === null ? null : pick(view, ["title", "players"]),
      };
    }),
    choices: comparedConsoles(data).map(({ group, console }) => ({
      group,
      console,
      choices: gameChoices(data, group, console),
    })),
  });
});

test("rank each player's drivers the way the app does", async () => {
  const { results } = data.dataset;
  await golden("views", {
    homes: GPU_GROUPS.map((group) => ({ group, sections: homeView(data, group) })),
    players: results.map((result) => ({
      group: result.gpuGroup,
      console: result.console,
      player: result.player,
      view: pick(playerView(data, result), [
        "readout",
        "splits",
        "unranked",
        "columns",
        "games",
        "graphs",
        "selected",
        "devices",
      ]),
    })),
    games: results.flatMap((result) =>
      result.games.map(({ game }) => ({
        group: result.gpuGroup,
        console: result.console,
        player: result.player,
        game,
        view: pick(gameView(data, result, game), ["title", "readout", "rows", "unranked"]),
      })),
    ),
  });
});

test("lay out each driver's delta graph the way the app does", async () => {
  const size = { width: 460, height: 184 };
  await golden("graph", {
    size,
    pad: PAD,
    graphs: data.dataset.results.flatMap((result) =>
      playerView(data, result).graphs.map((series) => ({
        points: series.points,
        // The SVG paths are the site's own; the app draws from the points.
        layout: pick(deltaGraph(series.points, size), [
          "width",
          "height",
          "stockY",
          "plot",
          "gridlines",
          "ticks",
          "points",
        ]),
      })),
    ),
  });
});
