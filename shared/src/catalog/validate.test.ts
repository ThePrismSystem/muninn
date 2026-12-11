import { describe, expect, test } from "vitest";

import { CatalogError, type CatalogIssue, validateCatalog } from "./validate.js";

const switchConsole = { id: "switch", name: "Nintendo Switch" };

const edenDuo = {
  id: "eden-duo",
  name: "Eden Duo",
  kind: "emulator",
  consoles: ["switch"],
  packages: ["dev.eden.duo"],
  renderers: ["vulkan"],
  customDrivers: { steps: ["Open Settings, then GPU driver."], writtenFor: "1.4.0" },
};

const purpleTurnip = {
  id: "purple-turnip",
  name: "Mr. Purple Turnip",
  repository: "MrPurple666/purple-turnip",
  gpuFamilies: ["adreno-7xx"],
};

const thorPro = {
  id: "thor-pro",
  name: "Thor Pro",
  soc: "Snapdragon 8 Gen 2",
  gpu: "Adreno 740",
  gpuGroup: "adreno-740",
  ramGb: 12,
};

const peanutsNative = {
  id: "peanuts-native",
  name: "Peanuts Native",
  kind: "native-port",
  consoles: ["switch"],
  packages: ["dev.nxnative.android.peanuts"],
  renderers: ["vulkan"],
  customDrivers: null,
};

const alphaQuest = { id: "alpha-quest", title: "Alpha Quest" };

function withGames(games: Record<string, unknown>, players: unknown[] = [edenDuo]) {
  return { ...catalogFixture(), players, games };
}

function catalogFixture() {
  return structuredClone({
    consoles: [switchConsole],
    players: [edenDuo],
    driverSources: [purpleTurnip],
    thorModels: [thorPro],
  });
}

function withPlayerConsoles(consoles: string[]) {
  return { ...catalogFixture(), players: [{ ...edenDuo, consoles }] };
}

function withConsoles(consoles: unknown[]) {
  return { ...catalogFixture(), consoles };
}

function withRepository(repository: string) {
  return { ...catalogFixture(), driverSources: [{ ...purpleTurnip, repository }] };
}

function twoPlayersWithPackage(packageName: string) {
  return {
    ...catalogFixture(),
    players: [
      { ...edenDuo, packages: [packageName] },
      { ...edenDuo, id: "eden-fork", name: "Eden Fork", packages: [packageName] },
    ],
  };
}

function openGlOnlyWithCustomDrivers() {
  return { ...catalogFixture(), players: [{ ...edenDuo, renderers: ["opengl"] }] };
}

function issuesOf(raw: unknown): readonly CatalogIssue[] {
  try {
    validateCatalog(raw);
  } catch (error) {
    if (error instanceof CatalogError) {
      return error.issues;
    }
    throw error;
  }
  throw new Error("expected validateCatalog to throw a CatalogError");
}

function expectIssues(raw: unknown, expected: CatalogIssue[]) {
  expect(issuesOf(raw)).toEqual(expected);
}

describe("validateCatalog", () => {
  test("accepts a valid catalog", () => {
    expect(validateCatalog(catalogFixture())).toEqual({ ...catalogFixture(), games: [] });
  });

  test("rejects a player whose console does not exist", () => {
    expectIssues(withPlayerConsoles(["wii"]), [
      { path: "players[0].consoles[0]", message: 'unknown console "wii"' },
    ]);
  });

  test("rejects a duplicate id within a list", () => {
    expectIssues(withConsoles([switchConsole, switchConsole]), [
      { path: "consoles[1].id", message: 'duplicate id "switch"' },
    ]);
  });

  test("rejects an unknown key", () => {
    // cspell:ignore consloes
    expect(() => validateCatalog({ ...catalogFixture(), consloes: [] })).toThrow(CatalogError);
  });

  test("rejects a package claimed by two players", () => {
    expectIssues(twoPlayersWithPackage("dev.eden.duo"), [
      {
        path: "players[1].packages[0]",
        message: 'package "dev.eden.duo" is listed by more than one player',
      },
    ]);
  });

  test("rejects custom drivers without the vulkan renderer", () => {
    expectIssues(openGlOnlyWithCustomDrivers(), [
      { path: "players[0].customDrivers", message: "custom drivers need the vulkan renderer" },
    ]);
  });

  test("rejects a malformed repository", () => {
    expect(issuesOf(withRepository("not a repo"))[0]?.path).toBe("driverSources[0].repository");
  });

  test("rejects a repository listed twice", () => {
    expectIssues(
      {
        ...catalogFixture(),
        driverSources: [purpleTurnip, { ...purpleTurnip, id: "purple-again" }],
      },
      [
        {
          path: "driverSources[1].repository",
          message: 'duplicate repository "MrPurple666/purple-turnip"',
        },
      ],
    );
  });

  test("rejects a Thor model in an unknown GPU group", () => {
    const raw = { ...catalogFixture(), thorModels: [{ ...thorPro, gpuGroup: "adreno-999" }] };
    expect(issuesOf(raw)[0]?.path).toBe("thorModels[0].gpuGroup");
  });

  test("lists each console's games and makes each native port a game", () => {
    const catalog = validateCatalog(
      withGames({ switch: { source: "Curated by pull request", games: [alphaQuest] } }, [
        edenDuo,
        peanutsNative,
      ]),
    );
    expect(catalog.games).toEqual([
      { id: "alpha-quest", title: "Alpha Quest", console: "switch", nativePort: false },
      { id: "peanuts-native", title: "Peanuts Native", console: "switch", nativePort: true },
    ]);
  });

  test("rejects a games file for an unknown console", () => {
    expectIssues(withGames({ wii: { source: "No-Intro", games: [] } }), [
      { path: "games.wii", message: 'unknown console "wii"' },
    ]);
  });

  test("rejects a game id repeated within a console", () => {
    expectIssues(withGames({ switch: { source: "No-Intro", games: [alphaQuest, alphaQuest] } }), [
      { path: "games.switch.games[1].id", message: 'duplicate id "alpha-quest"' },
    ]);
  });

  test("rejects a game that collides with a native port", () => {
    const collision = { id: "peanuts-native", title: "Peanuts" };
    expectIssues(
      withGames({ switch: { source: "No-Intro", games: [collision] } }, [edenDuo, peanutsNative]),
      [{ path: "games.switch.games[0].id", message: 'duplicate id "peanuts-native"' }],
    );
  });

  test("names the catalog itself when it isn't an object", () => {
    expect(issuesOf(null)[0]?.path).toBe("catalog");
  });

  test("reports every issue at once", () => {
    expect(issuesOf(withPlayerConsoles(["wii", "ps9"]))).toHaveLength(2);
  });
});
