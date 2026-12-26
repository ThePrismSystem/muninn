import {
  GPU_GROUPS,
  driverIdParts,
  type DriverSummary,
  type GameDriverResult,
  type GpuGroupId,
  type PlayerResult,
  type Standing,
} from "@muninn/shared";

import {
  formatDelta,
  formatNumber,
  formatUpdated,
  percentText,
  plural,
  type Delta,
} from "./format.js";
import {
  compareTitles,
  consoleName,
  driverName,
  driverSource,
  gameTitle,
  gpuName,
  groupLabel,
  paths,
  playerOf,
  type DriverSource,
} from "./names.js";

import type { SiteData } from "./data.js";
import type { GraphPoint } from "./graph.js";

export type Kind = "emulator" | "native-port" | null;

interface PlayerRow {
  readonly name: string;
  readonly kind: Kind;
  readonly href: string;
  readonly line: string;
  readonly delta: Delta | null;
  /** The delta is the recommended driver's lead, so it takes gold. */
  readonly best: boolean;
}

export interface ConsoleSection {
  readonly console: string;
  readonly name: string;
  /** The console's games, each compared across its players. */
  readonly gamesHref: string;
  readonly players: readonly PlayerRow[];
}

interface Readout {
  readonly title: string;
  readonly delta: Delta | null;
  /** The delta is a driver's lead, so it takes gold. */
  readonly best: boolean;
  readonly sentence: string;
  readonly source: DriverSource | null;
  /** The next driver down, with its glitch flag, which says why it isn't the answer. */
  readonly runnerUp: {
    readonly label: string;
    readonly delta: Delta;
    readonly flag: string | null;
  } | null;
}

interface SplitRow {
  readonly driver: string;
  readonly label: string;
  readonly devices: number;
  readonly delta: Delta;
  readonly best: boolean;
  readonly stock: boolean;
  readonly maintainerTested: boolean;
  readonly unverified: boolean;
  readonly flag: string | null;
  readonly releaseUrl: string | null;
}

export interface UnrankedNote {
  readonly label: string;
  readonly caption: string;
  /** Its glitch flag, as a ranked driver's row shows it. */
  readonly flag: string | null;
}

interface Column {
  readonly driver: string;
  readonly short: string;
  readonly label: string;
}

interface GameCell {
  readonly driver: string;
  readonly delta: Delta | null;
  readonly flagged: boolean;
  readonly best: boolean;
}

interface GameRow {
  readonly number: number;
  readonly game: string;
  readonly title: string;
  readonly href: string;
  /** The best driver's short name, "Stock", or "Not ranked yet". */
  readonly best: string;
  readonly cells: readonly GameCell[];
}

interface GraphSeries {
  readonly driver: string;
  readonly label: string;
  readonly short: string;
  readonly points: readonly GraphPoint[];
}

export interface Link {
  readonly label: string;
  readonly href: string;
  readonly current: boolean;
}

export interface Preview {
  readonly title: string;
  readonly description: string;
}

interface PageBase {
  readonly group: GpuGroupId;
  readonly gpu: string;
  readonly console: string;
  readonly consoleName: string;
  readonly consoleHref: string;
  readonly player: string;
  readonly name: string;
  readonly kind: Kind;
  readonly readout: Readout;
  readonly unranked: readonly UnrankedNote[];
  readonly updated: string;
  readonly preview: Preview;
  readonly groupLinks: readonly Link[];
}

export interface PlayerView extends PageBase {
  readonly splits: readonly SplitRow[];
  readonly columns: readonly Column[];
  readonly games: readonly GameRow[];
  readonly graphs: readonly GraphSeries[];
  /** The graph shown first: the recommendation when it has one, else the first column. */
  readonly selected: string | null;
  readonly tabs: readonly Link[];
  readonly devices: number;
}

interface GameDriverRow {
  readonly driver: string;
  readonly label: string;
  readonly devices: number;
  readonly delta: Delta;
  readonly best: boolean;
  readonly stock: boolean;
  readonly flagged: boolean;
  readonly maintainerTested: boolean;
  readonly unverified: boolean;
  readonly minorGlitches: string | null;
  readonly averageFps: string;
  readonly onePercentLowFps: string;
  readonly stuttersPerMinute: string;
  readonly releaseUrl: string | null;
}

export interface GameView extends PageBase {
  readonly game: string;
  readonly title: string;
  readonly playerHref: string;
  /** The comparison of this game's players, or null when no other player has it. */
  readonly compareHref: string | null;
  readonly rows: readonly GameDriverRow[];
}

export type LinkTarget =
  | { readonly kind: "home" }
  | { readonly kind: "player"; readonly console: string; readonly player: string }
  | {
      readonly kind: "game";
      readonly console: string;
      readonly player: string;
      readonly game: string;
    }
  | { readonly kind: "games"; readonly console: string }
  | { readonly kind: "compare"; readonly console: string; readonly game: string };

/** Game rows shown before "Show all". */
export const GAMES_SHOWN = 6;

const ROW_DIGITS = 1;
const CELL_DIGITS = 0;

/** Catalog order first, then anything the catalog doesn't know, in the order it came. */
function catalogOrder<T>(items: readonly T[], id: (item: T) => string, order: readonly string[]) {
  const rank = (item: T) => {
    const index = order.indexOf(id(item));
    return index === -1 ? order.length : index;
  };
  return items
    .map((item, index) => ({ item, index }))
    .sort((a, b) => rank(a.item) - rank(b.item) || a.index - b.index)
    .map(({ item }) => item);
}

/** Ranked, and so with a lead over stock: the dataset's schema gives every ranked driver one. */
function isRanked<T extends Standing>(entry: T): entry is T & { readonly percent: number } {
  return entry.ranked;
}

/** The summary behind a recommendation, which scoring only ever makes for a ranked driver. */
function recommendedSummary(
  result: PlayerResult,
  driver: string,
): DriverSummary & { percent: number } {
  const summary = result.drivers.find((entry) => entry.driver === driver);
  if (summary === undefined || !isRanked(summary)) {
    throw new Error(
      `${result.player} on ${result.gpuGroup} recommends ${driver}, which isn't among its ranked drivers`,
    );
  }
  return summary;
}

function recommendedDriver(result: PlayerResult): string | null {
  return result.recommendation.kind === "driver" ? result.recommendation.driver : null;
}

/** The most devices behind one driver in a single game: ranking is game by game, so a
 *  driver's devices across all games together can't rank it. */
function gameDevices(result: PlayerResult, driver: string): number {
  return Math.max(
    0,
    ...result.games.flatMap((game) =>
      game.drivers.filter((entry) => entry.driver === driver).map((entry) => entry.devices),
    ),
  );
}

function customDevices(result: PlayerResult): number {
  return Math.max(
    0,
    ...result.drivers
      .filter((entry) => entry.driver !== "stock" && entry.forThisGpu)
      .map((entry) => gameDevices(result, entry.driver)),
  );
}

/** Ranked drivers with the recommendation first, then by lead, highest first. */
function rankedOrder<T extends Standing & { readonly driver: string }>(
  drivers: readonly T[],
  first: string | null,
): (T & { readonly percent: number })[] {
  const lead = (entry: T & { readonly percent: number }) =>
    entry.driver === "stock" ? 0 : entry.percent;
  return drivers
    .filter((entry) => isRanked(entry))
    .sort((a, b) => {
      if (a.driver === first) {
        return -1;
      }
      if (b.driver === first) {
        return 1;
      }
      return lead(b) - lead(a);
    });
}

function familyName(id: string): string {
  return id
    .split("-")
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(" ");
}

/** What an unranked driver still needs, or why it can't be ranked here. The app's
 *  unrankedCaption in Ranking.kt words it the same. */
export function unrankedCaption(
  data: SiteData,
  driver: { readonly driver: string; readonly forThisGpu: boolean; readonly devices: number },
): string {
  const { minDevices } = data.dataset.config;
  if (!driver.forThisGpu) {
    const sourceId = driverIdParts(driver.driver)?.source;
    const families = data.catalog.driverSources
      .find((source) => source.id === sourceId)
      ?.gpuFamilies.map(familyName)
      .join(" and ");
    return `built for ${families ?? "a different GPU"}, not ranked here`;
  }
  return driver.devices < minDevices
    ? `needs ${plural(minDevices - driver.devices, "more device")}`
    : "not ranked yet";
}

function unrankedNotes(
  data: SiteData,
  drivers: readonly (DriverSummary | GameDriverResult)[],
): UnrankedNote[] {
  return drivers
    .filter((entry) => !isRanked(entry) && entry.driver !== "stock")
    .map((entry) => ({
      label: driverName(entry.driver, data.catalog).label,
      caption: unrankedCaption(data, entry),
      flag: glitchFlag(entry),
    }));
}

/** A driver's glitch flag: the games it breaks across a player's games, or this game. */
function glitchFlag(entry: DriverSummary | GameDriverResult): string | null {
  if ("flagged" in entry) {
    return entry.flagged ? "Crashes or breaks this game" : null;
  }
  return entry.flaggedGames.length > 0
    ? `Crashes or breaks ${plural(entry.flaggedGames.length, "game")}`
    : null;
}

function homeLine(
  data: SiteData,
  result: PlayerResult,
): { line: string; delta: Delta | null; best: boolean } {
  const { recommendation } = result;
  if (recommendation.kind === "driver") {
    const summary = recommendedSummary(result, recommendation.driver);
    const tested = summary.maintainerTested ? " · maintainer-tested" : "";
    return {
      line: `Use ${driverName(recommendation.driver, data.catalog).label} · ${plural(summary.devices, "device")}${tested}`,
      delta: formatDelta(summary.percent, ROW_DIGITS),
      best: true,
    };
  }
  if (recommendation.kind === "stock") {
    return {
      line: `Stock is fine here · ${plural(recommendedSummary(result, "stock").devices, "device")}`,
      delta: formatDelta(0, ROW_DIGITS),
      best: false,
    };
  }
  const { minDevices } = data.dataset.config;
  const devices = customDevices(result);
  return {
    line:
      devices < minDevices
        ? `Needs ${plural(minDevices, "device")} · ${String(devices)} so far`
        : `Not ranked yet · ${plural(devices, "device")}`,
    delta: null,
    best: false,
  };
}

/** One console's results in a GPU group, in catalog order. */
export function playersOf(data: SiteData, group: GpuGroupId, consoleId: string): PlayerResult[] {
  return catalogOrder(
    data.dataset.results.filter((entry) => entry.gpuGroup === group && entry.console === consoleId),
    (entry) => entry.player,
    data.catalog.players.map((entry) => entry.id),
  );
}

/** Each console with its players' best drivers, for one GPU group. */
export function homeView(data: SiteData, group: GpuGroupId): ConsoleSection[] {
  const results = data.dataset.results.filter((entry) => entry.gpuGroup === group);
  const consoles = catalogOrder(
    [...new Set(results.map((entry) => entry.console))],
    (id) => id,
    data.catalog.consoles.map((entry) => entry.id),
  );
  return consoles.map((consoleId) => ({
    console: consoleId,
    name: consoleName(consoleId, data.catalog),
    gamesHref: paths.games(group, consoleId),
    players: playersOf(data, group, consoleId).map((entry) => ({
      ...playerOf(entry.player, data.catalog),
      href: paths.player(group, consoleId, entry.player),
      ...homeLine(data, entry),
    })),
  }));
}

function hasGame(result: PlayerResult, game: string): boolean {
  return result.games.some((entry) => entry.game === game);
}

/** The target's page in a GPU group, or null when the group has no such page. */
function pageIn(data: SiteData, group: GpuGroupId, target: LinkTarget): string | null {
  if (target.kind === "home") {
    return paths.home(group);
  }
  const results = playersOf(data, group, target.console);
  switch (target.kind) {
    case "player":
      return results.some((entry) => entry.player === target.player)
        ? paths.player(group, target.console, target.player)
        : null;
    case "game":
      return results.some((entry) => entry.player === target.player && hasGame(entry, target.game))
        ? paths.game(group, target.console, target.player, target.game)
        : null;
    case "games":
      return results.length > 0 ? paths.games(group, target.console) : null;
    case "compare":
      return results.some((entry) => hasGame(entry, target.game))
        ? paths.compare(group, target.console, target.game)
        : null;
  }
}

/** The GPU switch: the same page in each group when it exists, else that group's home. */
export function groupLinks(data: SiteData, group: GpuGroupId, target: LinkTarget): Link[] {
  return GPU_GROUPS.map((other) => ({
    label: groupLabel(other, data.catalog),
    href: pageIn(data, other, target) ?? paths.home(other),
    current: other === group,
  }));
}

/** The group switch on a page that belongs to no group: each group's front page, none current. */
export function homeLinks(data: SiteData): Link[] {
  return GPU_GROUPS.map((group) => ({
    label: groupLabel(group, data.catalog),
    href: paths.home(group),
    current: false,
  }));
}

function wins(result: PlayerResult, driver: string): number {
  return result.games.filter((game) => {
    const entry = game.drivers.find((candidate) => candidate.driver === driver);
    return entry !== undefined && isRanked(entry) && entry.percent > 0;
  }).length;
}

function playerReadout(data: SiteData, result: PlayerResult, splits: readonly SplitRow[]): Readout {
  const { config } = data.dataset;
  const custom = splits.filter((row) => !row.stock);
  const recommended = recommendedDriver(result);
  if (result.recommendation.kind === "none") {
    return {
      title: "Not ranked yet",
      delta: null,
      best: false,
      sentence: `Each driver needs ${plural(config.minDevices, "device")} before it's ranked.`,
      source: null,
      runnerUp: null,
    };
  }
  const runner = custom.find((row) => row.driver !== recommended);
  const runnerUp =
    runner === undefined ? null : { label: runner.label, delta: runner.delta, flag: runner.flag };
  if (recommended === null) {
    return {
      title: "Stock is fine here",
      delta: formatDelta(0, ROW_DIGITS),
      best: false,
      sentence: `No driver beats stock by ${percentText(config.recommendMargin)} or more yet.`,
      source: null,
      runnerUp,
    };
  }
  const summary = recommendedSummary(result, recommended);
  const name = driverName(recommended, data.catalog);
  const { games } = summary;
  const won = wins(result, recommended);
  const scope =
    won === games
      ? games === 1
        ? "its one game"
        : `all ${plural(games, "game")}`
      : `${String(won)} of ${plural(games, "game")}`;
  return {
    title: `Use ${name.label}`,
    delta: formatDelta(summary.percent, ROW_DIGITS),
    best: true,
    sentence: `Faster than stock in ${scope}, backed by ${plural(summary.devices, "device")}.`,
    source: driverSource(name),
    runnerUp,
  };
}

/** The best driver for one game: the ranked, unflagged lead that beats stock by the margin. A
 *  driver id, "stock" when no driver beats it, or "none" when nothing is ranked. */
export function gameBest(data: SiteData, drivers: readonly GameDriverResult[]): string {
  const candidates = drivers
    .filter((entry) => isRanked(entry))
    .filter(
      (entry) =>
        !entry.flagged &&
        entry.driver !== "stock" &&
        entry.percent >= data.dataset.config.recommendMargin,
    );
  const best = candidates.reduce<(typeof candidates)[number] | null>(
    (top, entry) => (top === null || entry.percent > top.percent ? entry : top),
    null,
  );
  if (best !== null) {
    return best.driver;
  }
  return drivers.some((entry) => isRanked(entry)) ? "stock" : "none";
}

function bestLabel(best: string, columns: readonly Column[], data: SiteData): string {
  if (best === "stock") {
    return "Stock";
  }
  if (best === "none") {
    return "Not ranked yet";
  }
  return (
    columns.find((column) => column.driver === best)?.short ?? driverName(best, data.catalog).short
  );
}

function previewTitle(subject: string, gpu: string, readout: Readout): string {
  if (readout.best && readout.delta !== null) {
    return `${subject} on ${gpu}: ${readout.title.replace(/^Use /, "use ")} (${readout.delta.text})`;
  }
  return `${subject} on ${gpu}: ${readout.title.toLowerCase()}`;
}

function pageBase(
  data: SiteData,
  result: PlayerResult,
  readout: Readout,
  subject: string,
  target: LinkTarget,
) {
  const group = result.gpuGroup;
  const gpu = gpuName(group, data.catalog);
  const player = playerOf(result.player, data.catalog);
  return {
    group,
    gpu,
    console: result.console,
    consoleName: consoleName(result.console, data.catalog),
    consoleHref: `${paths.home(group)}#${result.console}`,
    player: result.player,
    name: player.name,
    kind: player.kind,
    readout,
    updated: formatUpdated(data.dataset.generatedAt),
    preview: {
      title: previewTitle(
        `${subject} (${consoleName(result.console, data.catalog)})`,
        gpu,
        readout,
      ),
      description: readout.sentence,
    },
    groupLinks: groupLinks(data, group, target),
  };
}

/** One player's splits, game table and graphs for one GPU group and console. */
export function playerView(data: SiteData, result: PlayerResult): PlayerView {
  const recommended = recommendedDriver(result);
  const splits: SplitRow[] = rankedOrder(result.drivers, recommended).map((entry) => {
    const name = driverName(entry.driver, data.catalog);
    return {
      driver: entry.driver,
      label: entry.driver === "stock" ? "Stock" : name.label,
      devices: entry.devices,
      delta: formatDelta(entry.driver === "stock" ? 0 : entry.percent, ROW_DIGITS),
      best: entry.driver === recommended,
      stock: entry.driver === "stock",
      maintainerTested: entry.maintainerTested,
      unverified: entry.unverified,
      flag: glitchFlag(entry),
      releaseUrl: name.releaseUrl,
    };
  });
  const custom = splits.filter((row) => !row.stock);
  const named = custom.map((row) => ({ row, short: driverName(row.driver, data.catalog).short }));
  const columns: Column[] = named.map(({ row, short }) => ({
    driver: row.driver,
    label: row.label,
    short: named.filter((other) => other.short === short).length > 1 ? row.label : short,
  }));
  const sortedGames = [...result.games].sort((a, b) =>
    compareTitles(
      gameTitle(result.console, a.game, data.catalog),
      gameTitle(result.console, b.game, data.catalog),
    ),
  );
  const games: GameRow[] = sortedGames.map((entry, index) => {
    const best = gameBest(data, entry.drivers);
    return {
      number: index + 1,
      game: entry.game,
      title: gameTitle(result.console, entry.game, data.catalog),
      href: paths.game(result.gpuGroup, result.console, result.player, entry.game),
      best: bestLabel(best, columns, data),
      cells: columns.map((column) => {
        const found = entry.drivers.find((candidate) => candidate.driver === column.driver);
        const ranked = found !== undefined && isRanked(found) ? found : null;
        return {
          driver: column.driver,
          delta: ranked === null ? null : formatDelta(ranked.percent, CELL_DIGITS),
          flagged: found?.flagged === true,
          best: best === column.driver,
        };
      }),
    };
  });
  const graphs: GraphSeries[] = columns.map((column) => ({
    driver: column.driver,
    label: column.label,
    short: column.short,
    points: sortedGames.map((entry, index) => {
      const found = entry.drivers.find((candidate) => candidate.driver === column.driver);
      const usable = found?.ranked === true && !found.flagged ? found.percent : null;
      return {
        number: index + 1,
        percent: usable ?? null,
        best: games[index]?.cells.find((cell) => cell.driver === column.driver)?.best === true,
      };
    }),
  }));
  const readout = playerReadout(data, result, splits);
  const tabs = playersOf(data, result.gpuGroup, result.console).map((entry) => ({
    label: playerOf(entry.player, data.catalog).name,
    href: paths.player(result.gpuGroup, result.console, entry.player),
    current: entry.player === result.player,
  }));
  const player = playerOf(result.player, data.catalog);
  return {
    ...pageBase(data, result, readout, player.name, {
      kind: "player",
      console: result.console,
      player: result.player,
    }),
    unranked: unrankedNotes(
      data,
      result.drivers.map((entry) => ({ ...entry, devices: gameDevices(result, entry.driver) })),
    ),
    splits,
    columns,
    games,
    graphs,
    selected:
      columns.find((column) => column.driver === recommended)?.driver ?? columns[0]?.driver ?? null,
    tabs,
    devices: Math.max(0, ...result.drivers.map((entry) => entry.devices)),
  };
}

/** One game's drivers for one player, with their frame rates. */
export function gameView(data: SiteData, result: PlayerResult, game: string): GameView {
  const drivers = result.games.find((entry) => entry.game === game)?.drivers ?? [];
  const best = gameBest(data, drivers);
  const bestDriver = best === "stock" || best === "none" ? null : best;
  const rows: GameDriverRow[] = rankedOrder(drivers, bestDriver).map((entry) => {
    const name = driverName(entry.driver, data.catalog);
    const stock = entry.driver === "stock";
    return {
      driver: entry.driver,
      label: name.label,
      devices: entry.devices,
      delta: formatDelta(stock ? 0 : entry.percent, ROW_DIGITS),
      best: entry.driver === bestDriver,
      stock,
      flagged: entry.flagged,
      minorGlitches:
        entry.minorGlitchDevices > 0
          ? `minor glitches on ${plural(entry.minorGlitchDevices, "device")}`
          : null,
      averageFps: formatNumber(entry.averageFps, ROW_DIGITS),
      onePercentLowFps: formatNumber(entry.onePercentLowFps, ROW_DIGITS),
      stuttersPerMinute: formatNumber(entry.stuttersPerMinute, ROW_DIGITS),
      maintainerTested: entry.maintainerTested,
      unverified: entry.unverified,
      releaseUrl: name.releaseUrl,
    };
  });
  const { config } = data.dataset;
  const title = gameTitle(result.console, game, data.catalog);
  const winner = rows.find((row) => row.best);
  const runner = rows.find((row) => !row.stock && !row.best);
  const runnerUp =
    runner === undefined
      ? null
      : {
          label: runner.label,
          delta: runner.delta,
          flag: runner.flagged ? "Crashes or breaks this game" : null,
        };
  let readout: Readout;
  if (winner !== undefined) {
    const name = driverName(winner.driver, data.catalog);
    readout = {
      title: `Use ${winner.label}`,
      delta: winner.delta,
      best: true,
      sentence: `Faster than stock in this game, backed by ${plural(winner.devices, "device")}.`,
      source: driverSource(name),
      runnerUp,
    };
  } else if (best === "stock") {
    readout = {
      title: "Stock is fine here",
      delta: formatDelta(0, ROW_DIGITS),
      best: false,
      sentence: `No driver beats stock by ${percentText(config.recommendMargin)} or more in this game yet.`,
      source: null,
      runnerUp,
    };
  } else {
    readout = {
      title: "Not ranked yet",
      delta: null,
      best: false,
      sentence: `Each driver needs ${plural(config.minDevices, "device")} before it's ranked.`,
      source: null,
      runnerUp: null,
    };
  }
  const player = playerOf(result.player, data.catalog);
  const players = playersOf(data, result.gpuGroup, result.console);
  return {
    ...pageBase(data, result, readout, `${title} in ${player.name}`, {
      kind: "game",
      console: result.console,
      player: result.player,
      game,
    }),
    unranked: unrankedNotes(data, drivers),
    game,
    title,
    playerHref: paths.player(result.gpuGroup, result.console, result.player),
    compareHref:
      players.filter((entry) => hasGame(entry, game)).length > 1
        ? paths.compare(result.gpuGroup, result.console, game)
        : null,
    rows,
  };
}
