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

function withRules(packageRules: unknown[]) {
  return { ...catalogFixture(), driverSources: [{ ...purpleTurnip, packageRules }] };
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
    const fixture = catalogFixture();
    expect(validateCatalog(fixture)).toEqual({
      ...fixture,
      driverSources: fixture.driverSources.map((source) => ({ ...source, packageRules: [] })),
      games: [],
    });
  });

  test("rejects a package rule whose pattern isn't a regular expression", () => {
    expect(issuesOf(withRules([{ match: "(", skip: true }]))).toContainEqual({
      path: "driverSources[0].packageRules[0].match",
      message: "not a regular expression",
    });
  });

  test("rejects a package rule with a family its source doesn't build for", () => {
    expect(issuesOf(withRules([{ match: "a8xx", gpuFamilies: ["adreno-8xx"] }]))).toContainEqual({
      path: "driverSources[0].packageRules[0].gpuFamilies",
      message: "adreno-8xx isn't one of the source's GPU families",
    });
  });

  test("gives a source without package rules none", () => {
    expect(validateCatalog(catalogFixture()).driverSources[0]?.packageRules).toEqual([]);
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

  test("rejects a player whose id is a page address on the site", () => {
    expectIssues({ ...catalogFixture(), players: [{ ...edenDuo, id: "games" }] }, [
      { path: "players[0].id", message: 'the id "games" is reserved for a page on the site' },
    ]);
  });

  test("rejects a player whose id stands for an app the catalog lacks", () => {
    expectIssues({ ...catalogFixture(), players: [{ ...edenDuo, id: "other" }] }, [
      {
        path: "players[0].id",
        message: 'the id "other" is reserved for apps the catalog lacks',
      },
    ]);
  });

  test("rejects a draft's unfinished driver steps", () => {
    const customDrivers = { steps: ["Open Settings.", "TODO: finish this"], writtenFor: "1.0" };
    expectIssues({ ...catalogFixture(), players: [{ ...edenDuo, customDrivers }] }, [
      { path: "players[0].customDrivers.steps[1]", message: "is still to be written" },
    ]);
  });

  test("rejects a draft that doesn't say which version its steps are for", () => {
    const customDrivers = { steps: ["Open Settings."], writtenFor: "TODO" };
    expectIssues({ ...catalogFixture(), players: [{ ...edenDuo, customDrivers }] }, [
      { path: "players[0].customDrivers.writtenFor", message: "is still to be written" },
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

  test("lists each console's games and no player", () => {
    const catalog = validateCatalog(
      withGames({ switch: { source: "Curated by pull request", games: [alphaQuest] } }, [
        edenDuo,
        peanutsNative,
      ]),
    );
    expect(catalog.games).toEqual([{ id: "alpha-quest", title: "Alpha Quest", console: "switch" }]);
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

  test("accepts a game that shares a native port's id", () => {
    const shared = { id: "peanuts-native", title: "Peanuts" };
    const catalog = validateCatalog(
      withGames({ switch: { source: "No-Intro", games: [shared] } }, [edenDuo, peanutsNative]),
    );
    expect(catalog.games).toEqual([{ id: "peanuts-native", title: "Peanuts", console: "switch" }]);
  });

  test("names the catalog itself when it isn't an object", () => {
    expect(issuesOf(null)[0]?.path).toBe("catalog");
  });

  test("reports every issue at once", () => {
    expect(issuesOf(withPlayerConsoles(["wii", "ps9"]))).toHaveLength(2);
  });
});
