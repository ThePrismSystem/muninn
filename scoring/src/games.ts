import type { GamesFile } from "@muninn/shared";

const ENTRY = /<(?<tag>game|machine)\b(?<attributes>[^>]*)>(?<body>[\s\S]*?)<\/\k<tag>>/g;
const CATEGORY = /<category>([^<]*)<\/category>/g;
/** The category Redump gives released games; its others are demos, discs and tools. */
const GAMES_CATEGORY = "Games";
const ATTRIBUTE = /([\w-]+)="([^"]*)"/g;
const ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'" };
const ENTITY = /&(#\d+|#x[\da-f]+|\w+);/gi;
const TAG_GROUP = /\s*[([]([^)\]]*)[)\]]/g;
const DECIMAL = 10;
const HEXADECIMAL = 16;
/** Builds that aren't the released game. */
const EXCLUDED_TAG = /^(?:Beta|Proto|Demo|Sample|Kiosk|Pirate|Debug|Program|Update|DLC)\b/i;
const REGION_ORDER = ["USA", "World", "Europe", "Japan"];
const FALLBACK_SLUG = "game";

export interface DatEntry {
  readonly name: string;
  readonly cloneOf: string | null;
  /** The entry's categories, in DATs that give them (Redump's and No-Intro's do). */
  readonly categories: readonly string[];
}

function decode(value: string): string {
  return value.replace(ENTITY, (match, entity: string) => {
    if (entity.startsWith("#x") || entity.startsWith("#X")) {
      return String.fromCodePoint(Number.parseInt(entity.slice(2), HEXADECIMAL));
    }
    if (entity.startsWith("#")) {
      return String.fromCodePoint(Number.parseInt(entity.slice(1), DECIMAL));
    }
    return ENTITIES[entity] ?? match;
  });
}

/**
 * Reads the game and machine entries of a Logiqx XML DAT. A clone names its parent
 * with cloneof, or, in DAT-o-MATIC's DATs, with cloneofid, the parent's id.
 */
export function parseDat(xml: string): DatEntry[] {
  const entries = [...xml.matchAll(ENTRY)].flatMap((entry) => {
    const attributes = new Map(
      [...(entry.groups?.attributes ?? "").matchAll(ATTRIBUTE)].map((match) => [
        match[1] ?? "",
        decode(match[2] ?? ""),
      ]),
    );
    const name = attributes.get("name");
    const categories = [...(entry.groups?.body ?? "").matchAll(CATEGORY)].map((match) =>
      decode(match[1] ?? ""),
    );
    return name === undefined ? [] : [{ name, attributes, categories }];
  });
  const nameById = new Map(
    entries.flatMap(({ name, attributes }) => {
      const id = attributes.get("id");
      return id === undefined ? [] : [[id, name] as const];
    }),
  );
  return entries.map(({ name, attributes, categories }) => {
    const parentId = attributes.get("cloneofid");
    const cloneOf =
      attributes.get("cloneof") ?? (parentId === undefined ? undefined : nameById.get(parentId));
    return { name, cloneOf: cloneOf ?? null, categories };
  });
}

function tags(name: string): string[] {
  return [...name.matchAll(TAG_GROUP)].map((match) => match[1] ?? "");
}

function title(name: string): string {
  return name.replace(TAG_GROUP, "").trim();
}

function regionRank(name: string): number {
  const regions = (tags(name)[0] ?? "").split(", ");
  const ranks = regions.map((region) => REGION_ORDER.indexOf(region)).filter((rank) => rank !== -1);
  return ranks.length === 0 ? REGION_ORDER.length : Math.min(...ranks);
}

function excluded(entry: DatEntry): boolean {
  return (
    (entry.categories.length > 0 && !entry.categories.includes(GAMES_CATEGORY)) ||
    entry.name.startsWith("[BIOS]") ||
    tags(entry.name).some((tag) => EXCLUDED_TAG.test(tag))
  );
}

/**
 * One title per parent/clone group, from the entry in the most preferred region:
 * USA, then World, Europe, Japan, then any. Drops BIOS files, builds that aren't the
 * released game and, in DATs that give categories, anything not in Games. Titles lose
 * their (…) and […] groups.
 */
export function oneGameOneRom(entries: readonly DatEntry[]): string[] {
  const best = new Map<string, DatEntry>();
  for (const entry of entries.filter((candidate) => !excluded(candidate))) {
    const key = entry.cloneOf ?? entry.name;
    const current = best.get(key);
    if (current === undefined || regionRank(entry.name) < regionRank(current.name)) {
      best.set(key, entry);
    }
  }
  // Groups without a clone link can still share an id ("Bust-A-Groove", "Bust A Groove"): keep
  // the spelling from the most preferred region.
  const byId = new Map<string, DatEntry>();
  for (const entry of [...best.values()].sort(
    (left, right) =>
      regionRank(left.name) - regionRank(right.name) ||
      title(left.name).localeCompare(title(right.name)),
  )) {
    const id = slugify(title(entry.name));
    if (!byId.has(id)) {
      byId.set(id, entry);
    }
  }
  return [...byId.values()]
    .map((entry) => title(entry.name))
    .sort((left, right) => left.localeCompare(right));
}

/** A game id from a title: accents dropped, & and + spelled out, other runs of symbols as "-". */
export function slugify(text: string): string {
  const slug = text
    .normalize("NFKD")
    .replace(/[̀-ͯ]/g, "")
    .toLowerCase()
    .replaceAll("&", " and ")
    .replaceAll("+", " plus ")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
  return slug === "" ? FALLBACK_SLUG : slug;
}

/**
 * A games file for the catalog. A title whose id is taken gets the next free -2, -3
 * and so on, skipping any id another title would get on its own.
 */
export function gamesFile(titles: readonly string[], source: string): GamesFile {
  const reserved = new Set(titles.map(slugify));
  const used = new Set<string>();
  return {
    source,
    games: titles.map((gameTitle) => {
      const base = slugify(gameTitle);
      let id = base;
      for (let number = 2; used.has(id); number += 1) {
        id = `${base}-${String(number)}`;
        if (reserved.has(id)) {
          id = base;
        }
      }
      used.add(id);
      return { id, title: gameTitle };
    }),
  };
}

const TDB_GAME = /<game\b[^>]*>([\s\S]*?)<\/game>/g;
const TDB_ENGLISH_TITLE = /<locale lang="EN">\s*<title>([^<]*)<\/title>/;
const TDB_GENRE = /<genre>([^<]*)<\/genre>/;
/** GameTDB's genres for entries that aren't games. */
const TDB_NOT_GAMES = new Set(["demo", "sampler", "software"]);
const DEMO_TITLE = /\bdemo(?: version)?$/i;

/**
 * Reads a GameTDB database (such as SwitchTDB) and keeps each English title once,
 * leaving out demos and tools.
 */
export function switchTdbTitles(xml: string): string[] {
  const titles = [...xml.matchAll(TDB_GAME)].flatMap((match) => {
    const body = match[1] ?? "";
    const genres = (TDB_GENRE.exec(body)?.[1] ?? "").split(",");
    const englishTitle = TDB_ENGLISH_TITLE.exec(body)?.[1];
    if (englishTitle === undefined || genres.some((genre) => TDB_NOT_GAMES.has(genre))) {
      return [];
    }
    const gameTitle = decode(englishTitle).trim();
    return gameTitle === "" || DEMO_TITLE.test(gameTitle) ? [] : [gameTitle];
  });
  return oncePerId(titles);
}

/**
 * The titles in sorted order, one per game id. Titles that differ only in case or
 * punctuation share an id; the first in sorted order stays.
 */
export function oncePerId(titles: readonly string[]): string[] {
  const bySlug = new Map<string, string>();
  for (const gameTitle of [...titles].sort((left, right) => left.localeCompare(right))) {
    if (!bySlug.has(slugify(gameTitle))) {
      bySlug.set(slugify(gameTitle), gameTitle);
    }
  }
  return [...bySlug.values()];
}

/** A games file as JSON with one game per line, so changes to the list read well in a diff. */
export function gamesFileJson(file: GamesFile): string {
  const games = file.games.map(
    (game) => `    { "id": ${JSON.stringify(game.id)}, "title": ${JSON.stringify(game.title)} }`,
  );
  const list = games.length === 0 ? "[]" : `[\n${games.join(",\n")}\n  ]`;
  return `{\n  "source": ${JSON.stringify(file.source)},\n  "games": ${list}\n}\n`;
}
