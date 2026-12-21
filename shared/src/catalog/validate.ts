import { OTHER_PLAYER } from "../runs/schema.js";

import { type Catalog, type CatalogGame, type RawCatalog, rawCatalogSchema } from "./schema.js";

export interface CatalogIssue {
  readonly path: string;
  readonly message: string;
}

/** Thrown with every problem found, so one run reports them all. */
export class CatalogError extends Error {
  readonly issues: readonly CatalogIssue[];

  constructor(issues: readonly CatalogIssue[]) {
    const lines = issues.map((issue) => `${issue.path}: ${issue.message}`);
    super(`The catalog has problems:\n${lines.join("\n")}`);
    this.name = "CatalogError";
    this.issues = issues;
  }
}

const LISTS = ["consoles", "players", "driverSources", "thorModels"] as const;

function formatPath(path: readonly PropertyKey[]): string {
  if (path.length === 0) {
    return "catalog";
  }
  return path
    .map((key, index) => {
      if (typeof key === "number") {
        return `[${String(key)}]`;
      }
      return index === 0 ? String(key) : `.${String(key)}`;
    })
    .join("");
}

function duplicateIds(catalog: RawCatalog): CatalogIssue[] {
  return LISTS.flatMap((list) => {
    const seen = new Set<string>();
    return catalog[list].flatMap((entry, index) => {
      if (seen.has(entry.id)) {
        return [{ path: `${list}[${String(index)}].id`, message: `duplicate id "${entry.id}"` }];
      }
      seen.add(entry.id);
      return [];
    });
  });
}

/** Ids no player can have, each with what it stands for. */
const RESERVED_PLAYER_IDS = new Map([
  // The site puts a console's games at the address a player with this id would have.
  ["games", "a page on the site"],
  [OTHER_PLAYER, "apps the catalog lacks"],
]);

function reservedPlayerIds(catalog: RawCatalog): CatalogIssue[] {
  return catalog.players.flatMap((player, index) => {
    const use = RESERVED_PLAYER_IDS.get(player.id);
    return use === undefined
      ? []
      : [
          {
            path: `players[${String(index)}].id`,
            message: `the id "${player.id}" is reserved for ${use}`,
          },
        ];
  });
}

/** How the pull request for a requested player marks what a person has to write. */
const UNWRITTEN = "TODO";

function unwrittenDrafts(catalog: RawCatalog): CatalogIssue[] {
  return catalog.players.flatMap(({ customDrivers }, index) => {
    if (!customDrivers) {
      return [];
    }
    const texts = [
      ...customDrivers.steps.map(
        (step, stepIndex) => [`steps[${String(stepIndex)}]`, step] as const,
      ),
      ["writtenFor", customDrivers.writtenFor] as const,
    ];
    return texts
      .filter(([, text]) => text.startsWith(UNWRITTEN))
      .map(([field]) => ({
        path: `players[${String(index)}].customDrivers.${field}`,
        message: "is still to be written",
      }));
  });
}

function duplicateRepositories(catalog: RawCatalog): CatalogIssue[] {
  const seen = new Set<string>();
  return catalog.driverSources.flatMap((source, index) => {
    if (seen.has(source.repository)) {
      return [
        {
          path: `driverSources[${String(index)}].repository`,
          message: `duplicate repository "${source.repository}"`,
        },
      ];
    }
    seen.add(source.repository);
    return [];
  });
}

function sharedPackages(catalog: RawCatalog): CatalogIssue[] {
  const seen = new Set<string>();
  return catalog.players.flatMap((player, playerIndex) =>
    player.packages.flatMap((packageName, packageIndex) => {
      if (seen.has(packageName)) {
        return [
          {
            path: `players[${String(playerIndex)}].packages[${String(packageIndex)}]`,
            message: `package "${packageName}" is listed by more than one player`,
          },
        ];
      }
      seen.add(packageName);
      return [];
    }),
  );
}

function unknownConsoles(catalog: RawCatalog): CatalogIssue[] {
  const known = new Set(catalog.consoles.map((entry) => entry.id));
  return catalog.players.flatMap((player, playerIndex) =>
    player.consoles.flatMap((consoleId, consoleIndex) =>
      known.has(consoleId)
        ? []
        : [
            {
              path: `players[${String(playerIndex)}].consoles[${String(consoleIndex)}]`,
              message: `unknown console "${consoleId}"`,
            },
          ],
    ),
  );
}

function customDriversWithoutVulkan(catalog: RawCatalog): CatalogIssue[] {
  return catalog.players.flatMap((player, index) =>
    player.customDrivers !== null && !player.renderers.includes("vulkan")
      ? [
          {
            path: `players[${String(index)}].customDrivers`,
            message: "custom drivers need the vulkan renderer",
          },
        ]
      : [],
  );
}

function gamesIssues(catalog: RawCatalog): CatalogIssue[] {
  const known = new Set(catalog.consoles.map((entry) => entry.id));
  return Object.entries(catalog.games).flatMap(([consoleId, file]) => {
    if (!known.has(consoleId)) {
      return [{ path: `games.${consoleId}`, message: `unknown console "${consoleId}"` }];
    }
    const seen = new Set<string>();
    return file.games.flatMap((game, index) => {
      if (seen.has(game.id)) {
        return [
          {
            path: `games.${consoleId}.games[${String(index)}].id`,
            message: `duplicate id "${game.id}"`,
          },
        ];
      }
      seen.add(game.id);
      return [];
    });
  });
}

function packageRuleIssues(catalog: RawCatalog): CatalogIssue[] {
  return catalog.driverSources.flatMap((source, sourceIndex) =>
    source.packageRules.flatMap((rule, ruleIndex): CatalogIssue[] => {
      const path = `driverSources[${String(sourceIndex)}].packageRules[${String(ruleIndex)}]`;
      try {
        new RegExp(rule.match);
      } catch {
        return [{ path: `${path}.match`, message: "not a regular expression" }];
      }
      if (!("gpuFamilies" in rule)) {
        return [];
      }
      return rule.gpuFamilies
        .filter((family) => !source.gpuFamilies.includes(family))
        .map((family) => ({
          path: `${path}.gpuFamilies`,
          message: `${family} isn't one of the source's GPU families`,
        }));
    }),
  );
}

/** Each console's listed games, in catalog order. */
function catalogGames(catalog: RawCatalog): CatalogGame[] {
  return catalog.consoles.flatMap((entry) =>
    (catalog.games[entry.id]?.games ?? []).map((game) => ({ ...game, console: entry.id })),
  );
}

/** Parses raw catalog data and checks the references between its files. */
export function validateCatalog(raw: unknown): Catalog {
  const parsed = rawCatalogSchema.safeParse(raw);
  if (!parsed.success) {
    throw new CatalogError(
      parsed.error.issues.map((issue) => ({
        path: formatPath(issue.path),
        message: issue.message,
      })),
    );
  }
  const catalog = parsed.data;
  const issues = [
    ...duplicateIds(catalog),
    ...reservedPlayerIds(catalog),
    ...unwrittenDrafts(catalog),
    ...duplicateRepositories(catalog),
    ...sharedPackages(catalog),
    ...unknownConsoles(catalog),
    ...customDriversWithoutVulkan(catalog),
    ...gamesIssues(catalog),
    ...packageRuleIssues(catalog),
  ];
  if (issues.length > 0) {
    throw new CatalogError(issues);
  }
  return { ...catalog, games: catalogGames(catalog) };
}
