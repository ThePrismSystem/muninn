import type { GamesFile } from "@muninn/shared";

const ENTRY = /<(?:game|machine)\b([^>]*)>/g;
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

/** Reads the game and machine entries of a Logiqx XML DAT. */
export function parseDat(xml: string): DatEntry[] {
  return [...xml.matchAll(ENTRY)].flatMap((entry) => {
    const attributes = new Map(
      [...(entry[1] ?? "").matchAll(ATTRIBUTE)].map((match) => [
        match[1] ?? "",
        decode(match[2] ?? ""),
      ]),
    );
    const name = attributes.get("name");
    return name === undefined ? [] : [{ name, cloneOf: attributes.get("cloneof") ?? null }];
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

function excluded(name: string): boolean {
  return name.startsWith("[BIOS]") || tags(name).some((tag) => EXCLUDED_TAG.test(tag));
}

/**
 * One title per parent/clone group, from the entry in the most preferred region:
 * USA, then World, Europe, Japan, then any. Drops BIOS files and builds that aren't
 * the released game. Titles lose their (…) and […] groups.
 */
export function oneGameOneRom(entries: readonly DatEntry[]): string[] {
  const best = new Map<string, DatEntry>();
  for (const entry of entries.filter((candidate) => !excluded(candidate.name))) {
    const key = entry.cloneOf ?? entry.name;
    const current = best.get(key);
    if (current === undefined || regionRank(entry.name) < regionRank(current.name)) {
      best.set(key, entry);
    }
  }
  return [...new Set([...best.values()].map((entry) => title(entry.name)))].sort((left, right) =>
    left.localeCompare(right),
  );
}

/** A game id from a title: accents dropped, & spelled out, other runs of symbols as "-". */
export function slugify(text: string): string {
  const slug = text
    .normalize("NFKD")
    .replace(/[̀-ͯ]/g, "")
    .toLowerCase()
    .replaceAll("&", " and ")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
  return slug === "" ? FALLBACK_SLUG : slug;
}

/** A games file for the catalog; titles whose ids repeat get -2, -3 and so on. */
export function gamesFile(titles: readonly string[], source: string): GamesFile {
  const used = new Map<string, number>();
  return {
    source,
    games: titles.map((gameTitle) => {
      const base = slugify(gameTitle);
      const count = (used.get(base) ?? 0) + 1;
      used.set(base, count);
      return { id: count === 1 ? base : `${base}-${String(count)}`, title: gameTitle };
    }),
  };
}
