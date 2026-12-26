import { describe, expect, test } from "vitest";

import { SAMPLE_DATA_DIR, loadSiteData } from "./data.js";
import {
  compareTitles,
  consoleName,
  driverName,
  gameTitle,
  gpuName,
  groupLabel,
  paths,
  playerOf,
} from "./names.js";

const { catalog } = loadSiteData(SAMPLE_DATA_DIR);

describe("driverName", () => {
  test("names stock plainly", () => {
    expect(driverName("stock", catalog)).toEqual({
      label: "Stock",
      short: "Stock",
      releaseUrl: null,
      repository: null,
    });
  });

  test("names a release by its source and links the release", () => {
    expect(driverName("k11mch1@v26.1.0", catalog)).toEqual({
      label: "K11MCH1 AdrenoTools drivers v26.1.0",
      short: "K11MCH1 AdrenoTools drivers",
      releaseUrl: "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
      repository: "K11MCH1/AdrenoToolsDrivers",
    });
  });

  test("links the releases page when the catalog doesn't list the release", () => {
    expect(driverName("weab-chan-turnip-ci@r5", catalog).releaseUrl).toBe(
      "https://github.com/Weab-chan/freedreno_turnip-CI/releases",
    );
  });

  test("names a driver id with no release by its source alone", () => {
    expect(driverName("k11mch1", catalog)).toEqual({
      label: "K11MCH1 AdrenoTools drivers",
      short: "K11MCH1 AdrenoTools drivers",
      releaseUrl: "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
      repository: "K11MCH1/AdrenoToolsDrivers",
    });
  });

  test("falls back to the id for a source the catalog lacks", () => {
    expect(driverName("ghost@1", catalog)).toEqual({
      label: "ghost@1",
      short: "ghost",
      releaseUrl: null,
      repository: null,
    });
  });
});

describe("catalog names", () => {
  test("use the catalog's name, or the id when it's missing", () => {
    expect(consoleName("gamecube", catalog)).toBe("GameCube");
    expect(consoleName("n64", catalog)).toBe("n64");
    expect(playerOf("peanuts-native", catalog)).toEqual({
      name: "Peanuts Native",
      kind: "native-port",
    });
    expect(playerOf("mupen", catalog)).toEqual({ name: "mupen", kind: null });
    expect(gameTitle("wii", "mario-galaxy", catalog)).toBe("Mario Galaxy");
    expect(gameTitle("wii", "mystery", catalog)).toBe("mystery");
  });

  test("order titles by their letters, ignoring accents and case, then as written", () => {
    const titles = [
      "Zelda",
      "Café Rush",
      "Metroid Prime: Remastered",
      "cafe rush",
      "Animal Crossing",
      "Metroid Prime 2",
    ];
    expect(titles.sort(compareTitles)).toEqual([
      "Animal Crossing",
      "Café Rush",
      "cafe rush",
      "Metroid Prime 2",
      "Metroid Prime: Remastered",
      "Zelda",
    ]);
  });

  test("take a game's title from its own console, since ids are unique only per console", () => {
    const shared = {
      ...catalog,
      games: [
        { id: "sonic", title: "Sonic the Hedgehog (Genesis)", console: "genesis" },
        { id: "sonic", title: "Sonic the Hedgehog (Master System)", console: "sms" },
      ],
    };
    expect(gameTitle("genesis", "sonic", shared)).toBe("Sonic the Hedgehog (Genesis)");
    expect(gameTitle("sms", "sonic", shared)).toBe("Sonic the Hedgehog (Master System)");
    expect(gameTitle("gamecube", "sonic", shared)).toBe("sonic");
  });

  test("name each GPU group by its Thor models and GPU", () => {
    expect(groupLabel("adreno-740", catalog)).toBe("Thor Base, Pro, Max");
    expect(groupLabel("adreno-650", catalog)).toBe("Thor Lite");
    expect(gpuName("adreno-740", catalog)).toBe("Adreno 740");
    const renamed = {
      ...catalog,
      thorModels: catalog.thorModels.map((model) => ({
        ...model,
        name: model.name.replace("Thor ", ""),
      })),
    };
    expect(groupLabel("adreno-740", renamed)).toBe("Base, Pro, Max");
    const bare = { ...catalog, thorModels: [] };
    expect(groupLabel("adreno-650", bare)).toBe("adreno-650");
    expect(gpuName("adreno-650", bare)).toBe("adreno-650");
  });
});

describe("paths", () => {
  test("put the default group at the root and the rest under their id", () => {
    expect(paths.home("adreno-740")).toBe("/");
    expect(paths.home("adreno-650")).toBe("/adreno-650/");
    expect(paths.player("adreno-740", "switch", "eden-duo")).toBe("/adreno-740/switch/eden-duo/");
    expect(paths.game("adreno-650", "switch", "eden-duo", "hades")).toBe(
      "/adreno-650/switch/eden-duo/hades/",
    );
  });

  test("put a console's comparisons under games", () => {
    expect(paths.games("adreno-740", "switch")).toBe("/adreno-740/switch/games/");
    expect(paths.compare("adreno-740", "switch", "hades")).toBe("/adreno-740/switch/games/hades/");
  });
});
