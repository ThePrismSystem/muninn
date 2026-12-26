import { formatNumber, formatUpdated, fpsText, plural } from "./format.js";
import { consoleName, driverName, gameTitle, gpuName, paths, playerOf } from "./names.js";
import { topRunView, type TopRunView } from "./top-run.js";
import { gameBest, groupLinks, playersOf, type Kind, type Link, type Preview } from "./view.js";

import type { SiteData } from "./data.js";
import type { GameDriverResult, GpuGroupId, PlayerResult, TopRun } from "@muninn/shared";

// The comparison of one console game's players. The app's CompareView.kt follows the same rules.

/** One player in a comparison, with its fastest run. */
export interface ComparedPlayer {
  readonly player: string;
  readonly name: string;
  readonly kind: Kind;
  /** The player's own page for this game. */
  readonly href: string;
  /** Its driver in this game and the devices behind it, or what it still needs. */
  readonly caption: string;
  /** Null when no driver has a frame rate. */
  readonly averageFps: string | null;
  readonly onePercentLowFps: string;
  readonly stuttersPerMinute: string;
  readonly ranked: boolean;
  /** Ahead of every other ranked player, so its frame rate takes gold. */
  readonly leads: boolean;
  readonly flagged: boolean;
  readonly topRun: TopRunView | null;
}

export interface CompareView {
  readonly gpu: string;
  readonly consoleName: string;
  readonly consoleHref: string;
  readonly gamesHref: string;
  readonly title: string;
  readonly players: readonly ComparedPlayer[];
  readonly updated: string;
  readonly preview: Preview;
  readonly groupLinks: readonly Link[];
}

export interface GameChoice {
  readonly game: string;
  readonly title: string;
  readonly href: string;
  readonly line: string;
}

/** A console's games with results, each in title order. */
export interface GameChoices {
  /** Games two or more players have. */
  readonly shared: readonly GameChoice[];
  readonly single: readonly GameChoice[];
}

/** A player's place in one game: its best driver there, and its frame rates as they read on screen. */
interface Standing {
  readonly player: string;
  readonly driver: GameDriverResult | null;
  readonly ranked: boolean;
  readonly average: number;
  readonly low: number;
  readonly topRun: TopRun | null;
}

const DIGITS = 1;
const NO_RATE = -1;

function rounded(value: number | null | undefined): number {
  return value === null || value === undefined ? NO_RATE : Number(formatNumber(value, DIGITS));
}

function hasRate(driver: GameDriverResult): driver is GameDriverResult & { averageFps: number } {
  return driver.averageFps !== null;
}

/** The fastest driver, an unflagged one when there is any. */
function fastest(drivers: readonly GameDriverResult[]): GameDriverResult | null {
  const [first] = drivers
    .filter((driver) => hasRate(driver))
    .sort((a, b) => Number(a.flagged) - Number(b.flagged) || b.averageFps - a.averageFps);
  return first ?? null;
}

function standing(data: SiteData, result: PlayerResult, game: string): Standing[] {
  const entry = result.games.find((candidate) => candidate.game === game);
  if (entry === undefined) {
    return [];
  }
  const best = gameBest(data, entry.drivers);
  const ranked = entry.drivers.find((driver) => driver.driver === best && hasRate(driver));
  const driver = ranked ?? fastest(entry.drivers);
  return [
    {
      player: result.player,
      driver,
      ranked: ranked !== undefined,
      average: rounded(driver?.averageFps),
      low: rounded(driver?.onePercentLowFps),
      topRun: entry.topRun,
    },
  ];
}

function bestFirst(a: Standing, b: Standing): number {
  return Number(b.ranked) - Number(a.ranked) || b.average - a.average || b.low - a.low;
}

/** The game's players in order: ranked ones first, then by frame rate and 1% low, then as the
 *  catalog lists them. */
function standingsOf(
  data: SiteData,
  group: GpuGroupId,
  consoleId: string,
  game: string,
): Standing[] {
  return playersOf(data, group, consoleId)
    .flatMap((result) => standing(data, result, game))
    .sort(bestFirst);
}

/** The first ranked player, unless the second matches it on both numbers or nobody else is ranked. */
function leaderOf(standings: readonly Standing[]): Standing | null {
  const [first, second] = standings.filter((entry) => entry.ranked);
  return first !== undefined && second !== undefined && bestFirst(first, second) !== 0
    ? first
    : null;
}

function familyName(id: string): string {
  return id
    .split("-")
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(" ");
}

/** What an unranked driver still needs, or why it can't be ranked here. */
function unrankedCaption(data: SiteData, driver: GameDriverResult): string {
  const { minDevices } = data.dataset.config;
  if (!driver.forThisGpu) {
    const sourceId = driver.driver.split("@")[0];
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

function caption(data: SiteData, { driver, ranked }: Standing): string {
  if (driver === null) {
    return "No frame rate yet";
  }
  return [
    driverName(driver.driver, data.catalog).label,
    ranked ? plural(driver.devices, "device") : unrankedCaption(data, driver),
    ...(driver.maintainerTested ? ["maintainer-tested"] : []),
    ...(driver.unverified ? ["unverified"] : []),
  ].join(" · ");
}

function rate(entry: Standing): string {
  return formatNumber(entry.driver?.averageFps ?? null, DIGITS);
}

/** Who has the game, then who leads it. */
function summary(
  data: SiteData,
  first: Standing,
  standings: readonly Standing[],
): { who: string; state: string } {
  const name = (entry: Standing) => playerOf(entry.player, data.catalog).name;
  const alone = standings.length === 1;
  const who = alone ? name(first) : plural(standings.length, "player");
  const leader = leaderOf(standings);
  if (leader !== null) {
    return { who, state: `${name(leader)} leads at ${fpsText(rate(leader))}` };
  }
  if (!first.ranked) {
    return { who, state: alone && first.driver === null ? "no frame rate yet" : "not ranked yet" };
  }
  if (alone) {
    return { who, state: fpsText(rate(first)) };
  }
  return {
    who,
    state:
      standings.filter((entry) => entry.ranked).length > 1
        ? `tied at ${fpsText(rate(first))}`
        : `only ${name(first)} is ranked`,
  };
}

function description(data: SiteData, standings: readonly Standing[]): string {
  const rates = standings
    .filter((entry) => entry.ranked)
    .map((entry) => `${playerOf(entry.player, data.catalog).name} ${rate(entry)}`);
  const lead = "Average fps with each player's best driver";
  return rates.length === 0 ? `${lead}.` : `${lead}: ${rates.join(", ")}.`;
}

/** Every player that has the game, best first. Null when nobody has it. */
export function compareView(
  data: SiteData,
  group: GpuGroupId,
  consoleId: string,
  game: string,
): CompareView | null {
  const standings = standingsOf(data, group, consoleId, game);
  const [first] = standings;
  if (first === undefined) {
    return null;
  }
  const leader = leaderOf(standings);
  const gpu = gpuName(group, data.catalog);
  const title = gameTitle(consoleId, game, data.catalog);
  const name = consoleName(consoleId, data.catalog);
  return {
    gpu,
    consoleName: name,
    consoleHref: `${paths.home(group)}#${consoleId}`,
    gamesHref: paths.games(group, consoleId),
    title,
    players: standings.map((entry) => ({
      ...playerOf(entry.player, data.catalog),
      player: entry.player,
      href: paths.game(group, consoleId, entry.player, game),
      caption: caption(data, entry),
      averageFps: entry.driver === null ? null : rate(entry),
      onePercentLowFps: formatNumber(entry.driver?.onePercentLowFps ?? null, DIGITS),
      stuttersPerMinute: formatNumber(entry.driver?.stuttersPerMinute ?? null, DIGITS),
      ranked: entry.ranked,
      leads: entry === leader,
      flagged: entry.driver?.flagged === true,
      topRun: entry.topRun === null ? null : topRunView(data, entry.topRun),
    })),
    updated: formatUpdated(data.dataset.generatedAt),
    preview: {
      title: `${title} (${name}) on ${gpu}: ${summary(data, first, standings).state}`,
      description: description(data, standings),
    },
    groupLinks: groupLinks(data, group, { kind: "compare", console: consoleId, game }),
  };
}

/** A console's games with results, and who leads each. */
export function gameChoices(data: SiteData, group: GpuGroupId, consoleId: string): GameChoices {
  const shared: GameChoice[] = [];
  const single: GameChoice[] = [];
  const ids = playersOf(data, group, consoleId).flatMap((result) =>
    result.games.map((entry) => entry.game),
  );
  const games = [...new Set(ids)]
    .map((game) => ({ game, title: gameTitle(consoleId, game, data.catalog) }))
    .sort((a, b) => a.title.localeCompare(b.title));
  for (const { game, title } of games) {
    const standings = standingsOf(data, group, consoleId, game);
    const [first, second] = standings;
    if (first !== undefined) {
      const { who, state } = summary(data, first, standings);
      (second === undefined ? single : shared).push({
        game,
        title,
        href: paths.compare(group, consoleId, game),
        line: `${who} · ${state}`,
      });
    }
  }
  return { shared, single };
}

/** A console with results in one GPU group. */
interface ConsoleId {
  readonly group: GpuGroupId;
  readonly console: string;
}

function unique<T>(items: readonly T[], keyOf: (item: T) => string): T[] {
  return [...new Map(items.map((item) => [keyOf(item), item])).values()];
}

/** Every game with a comparison page. */
export function comparisons(data: SiteData): (ConsoleId & { readonly game: string })[] {
  const all = data.dataset.results.flatMap((result) =>
    result.games.map(({ game }) => ({ group: result.gpuGroup, console: result.console, game })),
  );
  return unique(all, (entry) => paths.compare(entry.group, entry.console, entry.game));
}

/** Every console with a page of games to compare. */
export function comparedConsoles(data: SiteData): ConsoleId[] {
  const all = data.dataset.results.map((result) => ({
    group: result.gpuGroup,
    console: result.console,
  }));
  return unique(all, (entry) => paths.games(entry.group, entry.console));
}
