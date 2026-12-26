import { describe, expect, test } from "vitest";

import {
  comparedConsoles,
  compareView,
  comparisons,
  gameChoices,
  type CompareView,
} from "./compare.js";
import { SAMPLE_DATA_DIR, loadSiteData, type SiteData } from "./data.js";

import type { GameDriverResult } from "@muninn/shared";

// The app's CompareViewTest.kt holds the same cases: the two must agree.

const data = loadSiteData(SAMPLE_DATA_DIR);
const GROUP = "adreno-740";
const TEARS = "tears-of-the-kingdom";
const ODYSSEY = "super-mario-odyssey";
const XENOBLADE = "xenoblade-chronicles-3";
const K = "k11mch1@v26.1.0";
const W = "whitebelyash-turnip-ci@v1";

type Change = (driver: GameDriverResult) => GameDriverResult;

function compare(game: string, from: SiteData = data): CompareView {
  const view = compareView(from, GROUP, "switch", game);
  if (view === null) {
    throw new Error(`nobody has ${game}`);
  }
  return view;
}

/** The sample with the drivers changed in one game, for one player or for all of them. */
function withDrivers(
  player: string | null,
  game: string,
  change: Change,
  from: SiteData = data,
): SiteData {
  return {
    ...from,
    dataset: {
      ...from.dataset,
      results: from.dataset.results.map((result) =>
        result.gpuGroup !== GROUP || (player !== null && result.player !== player)
          ? result
          : {
              ...result,
              games: result.games.map((entry) =>
                entry.game === game ? { ...entry, drivers: entry.drivers.map(change) } : entry,
              ),
            },
      ),
    },
  };
}

function player(view: CompareView, id: string) {
  const found = view.players.find((entry) => entry.player === id);
  if (found === undefined) {
    throw new Error(`${id} isn't in the comparison`);
  }
  return found;
}

const order = (view: CompareView) => view.players.map((entry) => entry.player);
const leaders = (view: CompareView) =>
  view.players.filter((entry) => entry.leads).map((entry) => entry.player);

function line(game: string, from: SiteData = data): string | undefined {
  const { shared, single } = gameChoices(from, GROUP, "switch");
  return [...shared, ...single].find((choice) => choice.game === game)?.line;
}

describe("compareView", () => {
  test("orders the players by their best driver's frame rate", () => {
    const view = compare(TEARS);
    expect(view).toMatchObject({
      title: "Tears of the Kingdom",
      consoleName: "Switch",
      gpu: "Adreno 740",
      gamesHref: "/adreno-740/switch/games/",
    });
    expect(order(view)).toEqual(["asterwake", "eden-duo", "cherry-native"]);
    expect(view.players[0]).toMatchObject({
      name: "Asterwake",
      kind: "native-port",
      href: "/adreno-740/switch/asterwake/tears-of-the-kingdom/",
      caption: "Mr. Purple Turnip T22 · 4\u00A0devices",
      averageFps: "35.1",
      onePercentLowFps: "28.1",
      stuttersPerMinute: "1.5",
      ranked: true,
    });
    expect(leaders(view)).toEqual(["asterwake"]);
  });

  test("lists a player without enough devices last, with what it needs", () => {
    const fast = compare(
      TEARS,
      withDrivers("cherry-native", TEARS, (driver) => ({ ...driver, averageFps: 59 })),
    );
    expect(fast.players.at(-1)).toMatchObject({
      player: "cherry-native",
      ranked: false,
      caption: "Stock · needs 2\u00A0more devices · unverified",
      averageFps: "59.0",
      onePercentLowFps: "n/a",
    });
    expect(leaders(fast)).toEqual(["asterwake"]);
  });

  test("uses stock when nothing beats it", () => {
    expect(player(compare(ODYSSEY), "peanuts-native")).toMatchObject({
      caption: "Stock · 4\u00A0devices",
      averageFps: "30.0",
      ranked: true,
    });
  });

  test("has no leader on an exact tie", () => {
    const view = compare(ODYSSEY);
    expect(order(view)).toEqual(["eden-duo", "asterwake", "peanuts-native"]);
    expect(leaders(view)).toEqual([]);
  });

  test("lets the 1% low decide at the same frame rate", () => {
    const view = compare(
      ODYSSEY,
      withDrivers("asterwake", ODYSSEY, (driver) => ({ ...driver, onePercentLowFps: 27.8 })),
    );
    expect(leaders(view)).toEqual(["asterwake"]);
    expect(order(view)[0]).toBe("asterwake");
  });

  test("compares frame rates as they read on screen", () => {
    const view = compare(
      ODYSSEY,
      withDrivers("asterwake", ODYSSEY, (driver) => ({
        ...driver,
        averageFps: driver.averageFps === null ? null : driver.averageFps + 0.01,
      })),
    );
    expect(view.players[1]?.averageFps).toBe("34.5");
    expect(leaders(view)).toEqual([]);
  });

  test("puts an unknown 1% low after a known one", () => {
    const view = compare(
      ODYSSEY,
      withDrivers("eden-duo", ODYSSEY, (driver) => ({ ...driver, onePercentLowFps: null })),
    );
    expect(order(view)[0]).toBe("asterwake");
    expect(leaders(view)).toEqual(["asterwake"]);
  });

  test("keeps a player whose every run crashed", () => {
    const view = compare(
      TEARS,
      withDrivers("cherry-native", TEARS, (driver) => ({
        ...driver,
        averageFps: null,
        onePercentLowFps: null,
        ranked: false,
        percent: null,
        flagged: true,
      })),
    );
    expect(view.players.at(-1)).toMatchObject({
      player: "cherry-native",
      averageFps: null,
      caption: "No frame rate yet",
      flagged: false,
    });
  });

  test("picks an unranked player's fastest driver that isn't flagged", () => {
    const some = withDrivers("cherry-native", TEARS, (driver) => ({
      ...driver,
      flagged: driver.driver === K,
    }));
    expect(compare(TEARS, some).players.at(-1)).toMatchObject({
      averageFps: "28.5",
      flagged: false,
    });
    const all = withDrivers("cherry-native", TEARS, (driver) => ({ ...driver, flagged: true }));
    expect(compare(TEARS, all).players.at(-1)).toMatchObject({ averageFps: "29.6", flagged: true });
  });

  test("treats a best driver without a frame rate as unranked", () => {
    const missing = withDrivers("asterwake", TEARS, (driver) =>
      driver.driver === "stock" ? driver : { ...driver, averageFps: null },
    );
    expect(player(compare(TEARS, missing), "asterwake")).toMatchObject({
      ranked: false,
      averageFps: "30.0",
    });
  });

  test("says when an unranked driver is for another GPU, or only waiting for its rank", () => {
    const other = withDrivers("cherry-native", TEARS, (driver) => ({
      ...driver,
      driver: W,
      forThisGpu: false,
    }));
    expect(player(compare(TEARS, other), "cherry-native").caption).toContain(
      "built for Adreno 8xx, not ranked here",
    );
    const waiting = withDrivers("cherry-native", TEARS, (driver) => ({ ...driver, devices: 3 }));
    expect(player(compare(TEARS, waiting), "cherry-native").caption).toContain("not ranked yet");
  });

  test("labels a maintainer-tested driver", () => {
    const tested = withDrivers("asterwake", TEARS, (driver) => ({
      ...driver,
      maintainerTested: true,
    }));
    expect(player(compare(TEARS, tested), "asterwake").caption).toBe(
      "Mr. Purple Turnip T22 · 4\u00A0devices · maintainer-tested",
    );
  });

  test("carries each player's top run", () => {
    expect(compare(TEARS).players[0]?.topRun?.averageFps).toBe("37.2");
    expect(compareView(data, GROUP, "3ds", "pokemon-x")?.players[0]?.topRun).toBeNull();
  });

  test("is null for a game nobody has", () => {
    expect(compareView(data, GROUP, "switch", "pokemon-x")).toBeNull();
    expect(compareView(data, "adreno-650", "switch", ODYSSEY)).toBeNull();
  });

  test("names the leader and the ranked players in the link preview", () => {
    expect(compare(TEARS).preview).toEqual({
      title: "Tears of the Kingdom (Switch) on Adreno 740: Asterwake leads at 35.1\u00A0fps",
      description: "Average fps with each player's best driver: Asterwake 35.1, Eden Duo 32.4.",
    });
    expect(compare(ODYSSEY).preview.title).toBe(
      "Super Mario Odyssey (Switch) on Adreno 740: tied at 34.5\u00A0fps",
    );
    const none = withDrivers(null, TEARS, (driver) => ({ ...driver, ranked: false }));
    expect(compare(TEARS, none).preview).toEqual({
      title: "Tears of the Kingdom (Switch) on Adreno 740: not ranked yet",
      description: "Average fps with each player's best driver.",
    });
  });

  test("links the same game in the other GPU group", () => {
    expect(compare(TEARS).groupLinks[1]?.href).toBe(
      "/adreno-650/switch/games/tears-of-the-kingdom/",
    );
    expect(compare(ODYSSEY).groupLinks[1]?.href).toBe("/adreno-650/");
  });
});

describe("comparisons", () => {
  test("lists each group's consoles and games once", () => {
    const all = comparisons(data);
    const tears = all.filter((entry) => entry.game === TEARS);
    expect(tears).toEqual([
      { group: GROUP, console: "switch", game: TEARS },
      { group: "adreno-650", console: "switch", game: TEARS },
    ]);
    expect(comparedConsoles(data)).toHaveLength(6);
  });
});

describe("gameChoices", () => {
  test("lists shared games, then games one player has, each by title", () => {
    const { shared, single } = gameChoices(data, GROUP, "switch");
    expect(shared.map((choice) => choice.game)).toEqual([ODYSSEY, TEARS]);
    expect(shared[0]).toMatchObject({
      title: "Super Mario Odyssey",
      href: "/adreno-740/switch/games/super-mario-odyssey/",
    });
    expect(single).toHaveLength(28);
    const titles = single.map((choice) => choice.title);
    expect(titles).toEqual([...titles].sort((a, b) => a.localeCompare(b)));
  });

  test("says who leads", () => {
    expect(line(TEARS)).toBe("3\u00A0players · Asterwake leads at 35.1\u00A0fps");
    expect(line(ODYSSEY)).toBe("3\u00A0players · tied at 34.5\u00A0fps");
  });

  test("says when only one player or nobody is ranked", () => {
    const one = withDrivers("asterwake", TEARS, (driver) => ({ ...driver, ranked: false }));
    expect(line(TEARS, one)).toBe("3\u00A0players · only Eden Duo is ranked");
    const none = withDrivers(null, TEARS, (driver) => ({ ...driver, ranked: false }));
    expect(line(TEARS, none)).toBe("3\u00A0players · not ranked yet");
  });

  test("names the one player a game has", () => {
    expect(line(XENOBLADE)).toBe("Eden Duo · 34.5\u00A0fps");
    const unranked = withDrivers("eden-duo", XENOBLADE, (driver) => ({ ...driver, ranked: false }));
    expect(line(XENOBLADE, unranked)).toBe("Eden Duo · not ranked yet");
    const crashed = withDrivers("eden-duo", XENOBLADE, (driver) => ({
      ...driver,
      averageFps: null,
    }));
    expect(line(XENOBLADE, crashed)).toBe("Eden Duo · no frame rate yet");
  });

  test("is empty for a console without results", () => {
    expect(gameChoices(data, "adreno-650", "3ds")).toEqual({ shared: [], single: [] });
  });
});
