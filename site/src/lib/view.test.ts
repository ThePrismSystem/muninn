import { describe, expect, test } from "vitest";

import { SAMPLE_DATA_DIR, loadSiteData, type SiteData } from "./data.js";
import { gameView, groupLinks, homeView, playerView, type LinkTarget } from "./view.js";

import type { PlayerResult } from "@muninn/shared";

const data = loadSiteData(SAMPLE_DATA_DIR);
const K = "k11mch1@v26.1.0";
const P = "purple-turnip@T22";
const W = "weab-chan-turnip-ci@r5";

function result(group: string, consoleId: string, player: string): PlayerResult {
  const found = data.dataset.results.find(
    (entry) => entry.gpuGroup === group && entry.console === consoleId && entry.player === player,
  );
  if (found === undefined) {
    throw new Error(`no ${group} ${consoleId} ${player} in the sample`);
  }
  return found;
}

const eden = result("adreno-740", "switch", "eden-duo");
const peanuts = result("adreno-740", "switch", "peanuts-native");
const azahar = result("adreno-740", "3ds", "azahar");

describe("homeView", () => {
  test("lists consoles and players in catalog order with their line", () => {
    const sections = homeView(data, "adreno-740");
    expect(sections.map((section) => section.console)).toEqual([
      "switch",
      "3ds",
      "gamecube",
      "wii",
    ]);
    const [switchSection] = sections;
    expect(switchSection?.gamesHref).toBe("/adreno-740/switch/games/");
    expect(switchSection?.players).toEqual([
      {
        name: "Eden Duo",
        kind: "emulator",
        href: "/adreno-740/switch/eden-duo/",
        line: "Use K11MCH1 AdrenoTools drivers v26.1.0 · 6\u00A0devices",
        delta: { text: "+14.2%", trend: "ahead" },
        best: true,
      },
      {
        name: "Peanuts Native",
        kind: "native-port",
        href: "/adreno-740/switch/peanuts-native/",
        line: "Stock is fine here · 4\u00A0devices",
        delta: { text: "0.0%", trend: "even" },
        best: false,
      },
      {
        name: "Asterwake",
        kind: "native-port",
        href: "/adreno-740/switch/asterwake/",
        line: "Use Mr. Purple Turnip T22 · 4\u00A0devices",
        delta: { text: "+16.0%", trend: "ahead" },
        best: true,
      },
      {
        name: "Cherry Native",
        kind: "native-port",
        href: "/adreno-740/switch/cherry-native/",
        line: "Needs 3\u00A0devices · 1 so far",
        delta: null,
        best: false,
      },
    ]);
  });

  test("says how many devices a player still needs, counting custom drivers", () => {
    const row = homeView(data, "adreno-740").find((section) => section.console === "3ds")
      ?.players[0];
    expect(row?.line).toBe("Needs 3\u00A0devices · 2 so far");
    expect(row?.delta).toBeNull();
    expect(row?.best).toBe(false);
  });

  test("marks a maintainer-tested recommendation", () => {
    const tested: SiteData = {
      ...data,
      dataset: {
        ...data.dataset,
        results: [
          {
            ...peanuts,
            recommendation: { kind: "driver", driver: P },
          },
        ],
      },
    };
    expect(homeView(tested, "adreno-740")[0]?.players[0]?.line).toBe(
      "Use Mr. Purple Turnip T22 · 3\u00A0devices · maintainer-tested",
    );
  });

  test("shows the id of a console or player the catalog no longer has", () => {
    const stray: SiteData = {
      ...data,
      dataset: {
        ...data.dataset,
        results: [{ ...peanuts, console: "n64", player: "mupen" }],
      },
    };
    const [section] = homeView(stray, "adreno-740");
    expect(section?.name).toBe("n64");
    expect(section?.players[0]).toMatchObject({ name: "mupen", kind: null });
  });

  test("is empty for an empty dataset", () => {
    const empty: SiteData = { ...data, dataset: { ...data.dataset, results: [] } };
    expect(homeView(empty, "adreno-740")).toEqual([]);
  });
});

function renamed(result: PlayerResult, from: string, to: string): PlayerResult {
  const swap = <T extends { driver: string }>(entry: T): T =>
    entry.driver === from ? { ...entry, driver: to } : entry;
  return {
    ...result,
    recommendation:
      result.recommendation.kind === "driver" && result.recommendation.driver === from
        ? { kind: "driver", driver: to }
        : result.recommendation,
    drivers: result.drivers.map(swap),
    games: result.games.map((game) => ({ ...game, drivers: game.drivers.map(swap) })),
  };
}

describe("homeView order", () => {
  test("lists consoles the catalog lacks after the known ones, in the order they came", () => {
    const strays: SiteData = {
      ...data,
      dataset: {
        ...data.dataset,
        results: [
          { ...peanuts, console: "n64", player: "mupen" },
          { ...peanuts, console: "arcade", player: "cabinet" },
          peanuts,
        ],
      },
    };
    expect(homeView(strays, "adreno-740").map((section) => section.console)).toEqual([
      "switch",
      "n64",
      "arcade",
    ]);
  });
});

describe("playerView", () => {
  const view = playerView(data, eden);

  test("reads out the recommendation and what backs it", () => {
    expect(view.readout).toEqual({
      title: "Use K11MCH1 AdrenoTools drivers v26.1.0",
      delta: { text: "+14.2%", trend: "ahead" },
      best: true,
      sentence: "Faster than stock in all 30\u00A0games, backed by 6\u00A0devices.",
      source: {
        repository: "K11MCH1/AdrenoToolsDrivers",
        url: "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
      },
      runnerUp: {
        label: "Mr. Purple Turnip T22",
        delta: { text: "+15.2%", trend: "ahead" },
        flag: "Crashes or breaks 1\u00A0game",
      },
    });
  });

  test("leads the splits with the recommendation, even past a faster flagged driver", () => {
    expect(view.splits.map((row) => row.driver)).toEqual([K, P, "stock", W]);
    expect(view.splits.map((row) => row.best)).toEqual([true, false, false, false]);
    const [, purple, stock, weab] = view.splits;
    expect(purple?.flag).toBe("Crashes or breaks 1\u00A0game");
    expect(purple?.maintainerTested).toBe(true);
    expect(stock).toMatchObject({ stock: true, delta: { text: "0.0%", trend: "even" } });
    expect(weab).toMatchObject({
      unverified: true,
      delta: { text: "−1.8%", trend: "behind" },
      releaseUrl: "https://github.com/Weab-chan/freedreno_turnip-CI/releases",
    });
  });

  test("lists drivers that aren't ranked, with the reason", () => {
    expect(view.unranked).toEqual([
      {
        label: "whitebelyash Turnip CI v1",
        caption: "built for Adreno 8xx, not ranked here",
        flag: null,
      },
      { label: "Mr. Purple Turnip T21", caption: "needs 1\u00A0more device", flag: null },
    ]);
  });

  test("keeps the flag of a driver that isn't ranked but breaks games", () => {
    const T21 = "purple-turnip@T21";
    const flagged: PlayerResult = {
      ...eden,
      drivers: eden.drivers.map((entry) =>
        entry.driver === T21 ? { ...entry, flaggedGames: ["hades"] } : entry,
      ),
      games: eden.games.map((game) => ({
        ...game,
        drivers: game.drivers.map((entry) =>
          entry.driver === T21 && game.game === "hades" ? { ...entry, flagged: true } : entry,
        ),
      })),
    };
    const only: SiteData = { ...data, dataset: { ...data.dataset, results: [flagged] } };
    const note = (notes: readonly { label: string; flag: string | null }[]) =>
      notes.find((entry) => entry.label === "Mr. Purple Turnip T21")?.flag;
    expect(note(playerView(only, flagged).unranked)).toBe("Crashes or breaks 1\u00A0game");
    expect(note(gameView(only, flagged, "hades").unranked)).toBe("Crashes or breaks this game");
  });

  test("numbers games by title and marks each game's best driver", () => {
    expect(view.columns.map((column) => column.driver)).toEqual([K, P, W]);
    expect(view.games.map((row) => row.number)).toEqual(
      Array.from({ length: 30 }, (_, index) => index + 1),
    );
    const titles = view.games.map((row) => row.title);
    expect(titles).toEqual([...titles].sort((a, b) => a.localeCompare(b)));
    const tears = view.games.find((row) => row.game === "tears-of-the-kingdom");
    expect(tears?.href).toBe("/adreno-740/switch/eden-duo/tears-of-the-kingdom/");
    expect(tears?.cells.find((cell) => cell.driver === P)).toMatchObject({ flagged: true });
    expect(tears?.best).toBe("K11MCH1 AdrenoTools drivers");
    expect(tears?.cells.find((cell) => cell.driver === K)?.best).toBe(true);
  });

  test("shows n/a for a driver with no result in a game", () => {
    const remastered = view.games.find((row) => row.game === "metroid-prime-remastered");
    expect(remastered?.cells.find((cell) => cell.driver === W)?.delta).toBeNull();
  });

  test("draws a graph per column and selects the recommendation", () => {
    expect(view.graphs.map((graph) => graph.driver)).toEqual([K, P, W]);
    expect(view.graphs[0]?.points).toHaveLength(30);
    expect(view.selected).toBe(K);
    const purpleTears = view.graphs[1]?.points.find(
      (point) =>
        point.number === view.games.find((row) => row.game === "tears-of-the-kingdom")?.number,
    );
    expect(purpleTears?.percent).toBeNull();
  });

  test("gives tabs, the device count, the update time and a link preview", () => {
    expect(view.tabs).toEqual([
      { label: "Eden Duo", href: "/adreno-740/switch/eden-duo/", current: true },
      { label: "Peanuts Native", href: "/adreno-740/switch/peanuts-native/", current: false },
      { label: "Asterwake", href: "/adreno-740/switch/asterwake/", current: false },
      { label: "Cherry Native", href: "/adreno-740/switch/cherry-native/", current: false },
    ]);
    expect(view.devices).toBe(7);
    expect(view.updated).toBe("updated 11 Dec 2026, 03:00 UTC");
    expect(view.preview).toEqual({
      title: "Eden Duo (Switch) on Adreno 740: use K11MCH1 AdrenoTools drivers v26.1.0 (+14.2%)",
      description: "Faster than stock in all 30\u00A0games, backed by 6\u00A0devices.",
    });
    expect(view.consoleHref).toBe("/#switch");
  });

  test("says stock is fine when no driver beats it by the margin", () => {
    const stockView = playerView(data, peanuts);
    expect(stockView.readout).toMatchObject({
      title: "Stock is fine here",
      best: false,
      sentence: "No driver beats stock by 3% or more yet.",
      runnerUp: {
        label: "Mr. Purple Turnip T22",
        delta: { text: "+1.0%", trend: "ahead" },
        flag: null,
      },
    });
    expect(stockView.games[0]?.best).toBe("Stock");
    expect(stockView.preview.title).toBe(
      "Peanuts Native (Switch) on Adreno 740: stock is fine here",
    );
  });

  test("says what an unranked player needs, with no table or graph", () => {
    const none = playerView(data, azahar);
    expect(none.readout).toEqual({
      title: "Not ranked yet",
      delta: null,
      best: false,
      sentence: "Each driver needs 3\u00A0devices before it's ranked.",
      source: null,
      runnerUp: null,
    });
    expect(none.columns).toEqual([]);
    expect(none.graphs).toEqual([]);
    expect(none.selected).toBeNull();
    expect(none.games[0]?.best).toBe("Not ranked yet");
    expect(none.unranked).toEqual([
      {
        label: "K11MCH1 AdrenoTools drivers v26.1.0",
        caption: "needs 1\u00A0more device",
        flag: null,
      },
    ]);
  });

  test("counts only drivers built for this GPU, and says not ranked yet once enough devices are in", () => {
    const line = (patch: { readonly forThisGpu?: boolean; readonly devices?: number }) => {
      const custom = <T extends { readonly driver: string }>(entry: T): T =>
        entry.driver === "stock" ? entry : { ...entry, ...patch };
      const changed: PlayerResult = {
        ...azahar,
        drivers: azahar.drivers.map(custom),
        games: azahar.games.map((game) => ({ ...game, drivers: game.drivers.map(custom) })),
      };
      const only: SiteData = { ...data, dataset: { ...data.dataset, results: [changed] } };
      return homeView(only, "adreno-740")[0]?.players[0]?.line;
    };
    expect(line({ forThisGpu: false })).toBe("Needs 3\u00A0devices · 0 so far");
    expect(line({ devices: 3 })).toBe("Not ranked yet · 3\u00A0devices");
  });

  test("counts devices within one game, since a driver is ranked game by game", () => {
    const [game] = azahar.games;
    if (game === undefined) {
      throw new Error("azahar has no game in the sample");
    }
    const sparse: PlayerResult = {
      ...azahar,
      drivers: azahar.drivers.map((driver) => ({ ...driver, devices: 4 })),
      games: [game, { ...game, game: "pokemon-y" }],
    };
    const only: SiteData = { ...data, dataset: { ...data.dataset, results: [sparse] } };
    expect(homeView(only, "adreno-740")[0]?.players[0]?.line).toBe(
      "Needs 3\u00A0devices · 2 so far",
    );
    expect(playerView(only, sparse).unranked).toEqual([
      {
        label: "K11MCH1 AdrenoTools drivers v26.1.0",
        caption: "needs 1\u00A0more device",
        flag: null,
      },
    ]);
  });

  test("says how many games the recommended driver wins when it doesn't win them all", () => {
    const [first, ...rest] = eden.games;
    if (first === undefined) {
      throw new Error("eden has no games in the sample");
    }
    const lost: PlayerResult = {
      ...eden,
      games: [
        {
          ...first,
          drivers: first.drivers.map((driver) =>
            driver.driver === K ? { ...driver, percent: -0.02 } : driver,
          ),
        },
        ...rest,
      ],
    };
    expect(playerView(data, lost).readout.sentence).toBe(
      "Faster than stock in 29 of 30\u00A0games, backed by 6\u00A0devices.",
    );
  });

  test("gives no source link for a recommended driver the catalog doesn't know", () => {
    const ghost = renamed(eden, K, "ghost@1");
    expect(playerView(data, ghost).readout).toMatchObject({ title: "Use ghost@1", source: null });
    expect(gameView(data, ghost, "hades").readout).toMatchObject({
      title: "Use ghost@1",
      source: null,
    });
  });

  test("treats a ranked driver with no lead over stock as not ranked", () => {
    const unlinked: PlayerResult = {
      ...eden,
      drivers: eden.drivers.map((driver) =>
        driver.driver === W ? { ...driver, percent: null } : driver,
      ),
    };
    const view = playerView(data, unlinked);
    expect(view.splits.map((row) => row.driver)).not.toContain(W);
    expect(view.unranked).toContainEqual({
      label: "Weab-chan Turnip CI r5",
      caption: "not ranked yet",
      flag: null,
    });
  });

  test("names a game's best driver even when it isn't one of the player's columns", () => {
    const unlinked: PlayerResult = {
      ...eden,
      recommendation: { kind: "stock" },
      drivers: eden.drivers.map((driver) =>
        driver.driver === K ? { ...driver, percent: null } : driver,
      ),
    };
    const view = playerView(data, unlinked);
    expect(view.columns.map((column) => column.driver)).not.toContain(K);
    expect(view.games.find((row) => row.game === "hades")?.best).toBe(
      "K11MCH1 AdrenoTools drivers",
    );
  });

  test("fails loudly when a recommendation names a driver its result doesn't list", () => {
    const broken: PlayerResult = {
      ...eden,
      drivers: eden.drivers.filter((driver) => driver.driver !== K),
    };
    expect(() => playerView(data, broken)).toThrow(
      `eden-duo on adreno-740 recommends ${K}, which isn't among its ranked drivers`,
    );
  });

  test("names the console in the link preview, so one player's consoles read apart", () => {
    const wii = playerView(data, result("adreno-740", "wii", "dolphin")).preview.title;
    const gamecube = playerView(data, result("adreno-740", "gamecube", "dolphin")).preview.title;
    expect(wii).toMatch(/^Dolphin \(Wii\) on Adreno 740: /);
    expect(gamecube).toMatch(/^Dolphin \(GameCube\) on Adreno 740: /);
  });

  test("says its one game when a driver has only one", () => {
    const dolphin = playerView(data, result("adreno-740", "wii", "dolphin"));
    expect(dolphin.readout.sentence).toBe(
      "Faster than stock in its one game, backed by 3\u00A0devices.",
    );
  });

  test("uses full labels when two columns share a source", () => {
    const twins: PlayerResult = {
      ...eden,
      drivers: eden.drivers.map((driver) =>
        driver.driver === W ? { ...driver, driver: "purple-turnip@T20" } : driver,
      ),
    };
    expect(playerView(data, twins).columns.map((column) => column.short)).toEqual([
      "K11MCH1 AdrenoTools drivers",
      "Mr. Purple Turnip T22",
      "Mr. Purple Turnip T20",
    ]);
  });
});

describe("gameView", () => {
  test("ranks one game's drivers with their frame rates", () => {
    const view = gameView(data, eden, "xenoblade-chronicles-3");
    expect(view.title).toBe("Xenoblade Chronicles 3");
    expect(view.readout.title).toBe("Use Mr. Purple Turnip T22");
    expect(view.rows[0]).toMatchObject({ driver: P, best: true });
    const weab = view.rows.find((row) => row.driver === W);
    expect(weab).toMatchObject({
      averageFps: "n/a",
      onePercentLowFps: "n/a",
      stuttersPerMinute: "n/a",
    });
    expect(view.rows.find((row) => row.stock)?.averageFps).toBe("30.0");
    expect(weab).toMatchObject({ unverified: true, maintainerTested: false });
    expect(view.preview.title).toBe(
      "Xenoblade Chronicles 3 in Eden Duo (Switch) on Adreno 740: use Mr. Purple Turnip T22 (+15.0%)",
    );
    expect(view.playerHref).toBe("/adreno-740/switch/eden-duo/");
  });

  test("marks a maintainer-tested driver in one game", () => {
    const tested: PlayerResult = {
      ...eden,
      games: eden.games.map((game) => ({
        ...game,
        drivers: game.drivers.map((driver) =>
          driver.driver === P ? { ...driver, maintainerTested: true } : driver,
        ),
      })),
    };
    const view = gameView(data, tested, "xenoblade-chronicles-3");
    expect(view.rows.find((row) => row.driver === P)).toMatchObject({
      maintainerTested: true,
      unverified: false,
    });
  });

  test("notes minor glitches without flagging them", () => {
    const view = gameView(data, eden, "super-mario-odyssey");
    expect(view.rows.find((row) => row.driver === P)).toMatchObject({
      flagged: false,
      minorGlitches: "minor glitches on 1\u00A0device",
    });
  });

  test("flags a next best driver that breaks the game", () => {
    expect(gameView(data, eden, "tears-of-the-kingdom").readout.runnerUp).toEqual({
      label: "Mr. Purple Turnip T22",
      delta: { text: "+5.0%", trend: "ahead" },
      flag: "Crashes or breaks this game",
    });
    expect(gameView(data, eden, "xenoblade-chronicles-3").readout.runnerUp?.flag).toBeNull();
  });

  test("says stock is fine in a game no driver beats by the margin", () => {
    const view = gameView(data, peanuts, "super-mario-odyssey");
    expect(view.readout).toMatchObject({
      title: "Stock is fine here",
      best: false,
      sentence: "No driver beats stock by 3% or more in this game yet.",
    });
  });

  test("links the comparison when another player has the game", () => {
    expect(gameView(data, eden, "tears-of-the-kingdom").compareHref).toBe(
      "/adreno-740/switch/games/tears-of-the-kingdom/",
    );
    expect(gameView(data, eden, "xenoblade-chronicles-3").compareHref).toBeNull();
  });

  test("says not ranked yet for a game the result doesn't have", () => {
    const view = gameView(data, eden, "missing-game");
    expect(view.readout.title).toBe("Not ranked yet");
    expect(view.rows).toEqual([]);
  });

  test("says not ranked yet for a game no driver is ranked in", () => {
    expect(gameView(data, azahar, "pokemon-x").readout.title).toBe("Not ranked yet");
  });
});

describe("groupLinks", () => {
  test("links the same page in the other group when it exists", () => {
    expect(
      groupLinks(data, "adreno-740", { kind: "player", console: "switch", player: "eden-duo" }),
    ).toEqual([
      { label: "Thor Base, Pro, Max", href: "/adreno-740/switch/eden-duo/", current: true },
      { label: "Thor Lite", href: "/adreno-650/switch/eden-duo/", current: false },
    ]);
  });

  test("falls back to the other group's home when it doesn't", () => {
    expect(
      groupLinks(data, "adreno-740", { kind: "player", console: "wii", player: "dolphin" })[1]
        ?.href,
    ).toBe("/adreno-650/");
    expect(
      groupLinks(data, "adreno-740", {
        kind: "game",
        console: "switch",
        player: "eden-duo",
        game: "hades",
      })[1]?.href,
    ).toBe("/adreno-650/");
    expect(groupLinks(data, "adreno-650", { kind: "home" }).map((link) => link.href)).toEqual([
      "/",
      "/adreno-650/",
    ]);
  });

  test("links a console's games and a comparison in the other group when it has them", () => {
    const href = (target: LinkTarget) => groupLinks(data, "adreno-740", target)[1]?.href;
    expect(href({ kind: "games", console: "switch" })).toBe("/adreno-650/switch/games/");
    expect(href({ kind: "games", console: "wii" })).toBe("/adreno-650/");
    expect(href({ kind: "compare", console: "switch", game: "tears-of-the-kingdom" })).toBe(
      "/adreno-650/switch/games/tears-of-the-kingdom/",
    );
    expect(href({ kind: "compare", console: "switch", game: "hades" })).toBe("/adreno-650/");
  });
});
