import type { GpuGroupId, PublishedCatalog } from "@muninn/shared";

export interface DriverName {
  readonly label: string;
  readonly short: string;
  readonly releaseUrl: string | null;
  readonly repository: string | null;
}

export const DEFAULT_GPU_GROUP: GpuGroupId = "adreno-740";

export const REPOSITORY_URL = "https://github.com/ThePrismSystem/muninn";

const MODEL_PREFIX = "Thor ";
const gameTitles = new WeakMap<PublishedCatalog, Map<string, string>>();

/** "stock", or "<source>@<release>" named by its source and linked to its release. */
export function driverName(driver: string, catalog: PublishedCatalog): DriverName {
  if (driver === "stock") {
    return { label: "Stock", short: "Stock", releaseUrl: null, repository: null };
  }
  const at = driver.indexOf("@");
  const sourceId = at === -1 ? driver : driver.slice(0, at);
  const release = at === -1 ? "" : driver.slice(at + 1);
  const source = catalog.driverSources.find((entry) => entry.id === sourceId);
  if (source === undefined) {
    return { label: driver, short: sourceId, releaseUrl: null, repository: null };
  }
  const listed = catalog.releases[source.id]?.find((entry) => entry.tag === release);
  return {
    label: release === "" ? source.name : `${source.name} ${release}`,
    short: source.name,
    releaseUrl: listed?.url ?? `https://github.com/${source.repository}/releases`,
    repository: source.repository,
  };
}

export function consoleName(id: string, catalog: PublishedCatalog): string {
  return catalog.consoles.find((entry) => entry.id === id)?.name ?? id;
}

export function playerOf(
  id: string,
  catalog: PublishedCatalog,
): { name: string; kind: "emulator" | "native-port" | null } {
  const player = catalog.players.find((entry) => entry.id === id);
  return player === undefined ? { name: id, kind: null } : { name: player.name, kind: player.kind };
}

export function gameTitle(id: string, catalog: PublishedCatalog): string {
  let titles = gameTitles.get(catalog);
  if (titles === undefined) {
    titles = new Map(catalog.games.map((game) => [game.id, game.title]));
    gameTitles.set(catalog, titles);
  }
  return titles.get(id) ?? id;
}

/** The group's Thor models, such as "Thor Base, Pro, Max". */
export function groupLabel(group: GpuGroupId, catalog: PublishedCatalog): string {
  const names = catalog.thorModels
    .filter((model) => model.gpuGroup === group)
    .map((model) => model.name);
  if (names.length === 0) {
    return group;
  }
  return names.every((name) => name.startsWith(MODEL_PREFIX))
    ? `${MODEL_PREFIX}${names.map((name) => name.slice(MODEL_PREFIX.length)).join(", ")}`
    : names.join(", ");
}

/** The group's GPU, such as "Adreno 740". */
export function gpuName(group: GpuGroupId, catalog: PublishedCatalog): string {
  return catalog.thorModels.find((model) => model.gpuGroup === group)?.gpu ?? group;
}

export const paths = {
  home: (group: GpuGroupId): string => (group === DEFAULT_GPU_GROUP ? "/" : `/${group}/`),
  player: (group: GpuGroupId, consoleId: string, player: string): string =>
    `/${group}/${consoleId}/${player}/`,
  game: (group: GpuGroupId, consoleId: string, player: string, game: string): string =>
    `/${group}/${consoleId}/${player}/${game}/`,
  method: "/method/",
  data: "/data/",
} as const;
