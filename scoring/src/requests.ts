import {
  OTHER_PLAYER,
  publishedVersion,
  requestedAppSchema,
  type Catalog,
  type Player,
  type RequestedApp,
  type RunExport,
  type Session,
} from "@muninn/shared";
import { z } from "zod";

import { slugify } from "./games.js";
import { groupBy } from "./results.js";

const MAX_VERSIONS = 5;
const MAX_NAME = 50;
/** The characters a requested app's name keeps: letters, digits and simple punctuation. */
const NAME_CHARACTERS = String.raw`\p{L}\p{M}\p{N} .+_'()-`;
const NOT_NAME_CHARACTER = new RegExp(`[^${NAME_CHARACTERS}]`, "gu");

/** A name plainName gives: plain words up to MAX_NAME code points. */
const plainNameSchema = z
  .string()
  .regex(new RegExp(`^[${NAME_CHARACTERS}]+$`, "u"))
  .refine(
    (name) => Array.from(name).length <= MAX_NAME,
    `must be ${String(MAX_NAME)} characters at most`,
  );

/**
 * An app owners recorded that the catalog lacks, and how many asked. It names no device.
 * The propose job reads it from another job's artifact, so the name is checked again.
 */
export const playerRequestSchema = z.strictObject({
  package: requestedAppSchema.shape.package,
  name: z.union([plainNameSchema, requestedAppSchema.shape.package]),
  /** In catalog order. */
  consoles: z.array(z.string()).min(1),
  /** The versions recorded, newest session first. */
  versions: z.array(publishedVersion),
  devices: z.int().positive(),
  sessions: z.int().positive(),
});
export type PlayerRequest = z.infer<typeof playerRequestSchema>;

/**
 * An app's name with only letters, digits and simple punctuation. A phone can send any
 * text, and the name goes into a public pull request.
 */
function plainName(app: RequestedApp): string {
  const words = app.name.replaceAll(NOT_NAME_CHARACTER, " ").replaceAll(/ +/g, " ").trim();
  // By code point, so the cut can't leave half a character.
  const plain = Array.from(words).slice(0, MAX_NAME).join("").trim();
  return plain === "" ? app.package : plain;
}

interface AppSession {
  readonly app: RequestedApp;
  readonly session: Session;
}

/** The name most devices gave the app, then the first by alphabet. */
function commonName(sent: readonly AppSession[]): string {
  const devices = groupBy(sent, ({ app }) => plainName(app));
  const [first] = [...devices]
    .map(([name, from]) => ({ name, count: deviceCount(from) }))
    .sort((left, right) => right.count - left.count || left.name.localeCompare(right.name));
  return first?.name ?? "";
}

function deviceCount(sent: readonly AppSession[]): number {
  return new Set(sent.map(({ session }) => session.deviceKey)).size;
}

function sentVersions(sent: readonly AppSession[]): string[] {
  const newest = [...sent]
    .sort((left, right) => right.session.submittedAt.localeCompare(left.session.submittedAt))
    .map(({ session }) => session.playerVersion)
    .filter((version) => publishedVersion.safeParse(version).success);
  return [...new Set(newest)].slice(0, MAX_VERSIONS);
}

/** The apps in held sessions from visible devices that no catalog player has, most devices first. */
export function playerRequests(runExport: RunExport, catalog: Catalog): PlayerRequest[] {
  const hidden = new Set(runExport.hiddenDevices);
  const known = new Set(catalog.players.flatMap((player) => player.packages));
  const sent = runExport.sessions.flatMap((session): AppSession[] =>
    session.status === "held" &&
    session.player === OTHER_PLAYER &&
    session.app &&
    !hidden.has(session.deviceKey) &&
    !known.has(session.app.package)
      ? [{ app: session.app, session }]
      : [],
  );
  return [...groupBy(sent, ({ app }) => app.package)]
    .map(([name, from]) => ({
      package: name,
      name: commonName(from),
      consoles: catalog.consoles
        .map((entry) => entry.id)
        .filter((id) => from.some(({ session }) => session.console === id)),
      versions: sentVersions(from),
      devices: deviceCount(from),
      sessions: from.length,
    }))
    .sort(
      (left, right) =>
        right.devices - left.devices ||
        right.sessions - left.sessions ||
        left.package.localeCompare(right.package),
    );
}

/** Marks what a person has to write. Catalog validation refuses it. */
const UNWRITTEN = "TODO";
/** Ids that catalog validation refuses for a player. */
const RESERVED_IDS = ["games", OTHER_PLAYER];

function draftId(request: PlayerRequest, taken: ReadonlySet<string>): string {
  const fromPackage = slugify(request.package);
  const named = /[a-z0-9]/i.test(request.name) ? slugify(request.name) : fromPackage;
  const last = slugify(request.package.split(".").at(-1) ?? "");
  return [named, `${named}-${last}`].find((id) => !taken.has(id)) ?? fromPackage;
}

/** The catalog's players, then a draft for each request that a person has to finish. */
export function withDrafts(
  players: readonly Player[],
  requests: readonly PlayerRequest[],
): Player[] {
  const taken = new Set([...RESERVED_IDS, ...players.map((player) => player.id)]);
  const drafts = requests.map((request): Player => {
    const id = draftId(request, taken);
    taken.add(id);
    return {
      id,
      name: request.name,
      kind: "emulator",
      consoles: [...request.consoles],
      packages: [request.package],
      renderers: ["vulkan"],
      customDrivers: {
        steps: [`${UNWRITTEN}: say how to pick a driver in ${request.name}`],
        writtenFor: request.versions[0] ?? UNWRITTEN,
      },
    };
  });
  return [...players, ...drafts];
}
