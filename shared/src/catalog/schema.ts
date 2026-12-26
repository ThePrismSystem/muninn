import { z } from "zod";

import { androidPackage, distinct, label, slug, text } from "../fields.js";

/** The Thor GPU groups results are pooled by. */
export const GPU_GROUPS = ["adreno-740", "adreno-650"] as const;
export type GpuGroupId = (typeof GPU_GROUPS)[number];

/** The GPU families a driver source can target. */
export const GPU_FAMILIES = ["adreno-6xx", "adreno-7xx", "adreno-8xx"] as const;
export type GpuFamily = (typeof GPU_FAMILIES)[number];

/** The GPU family each group's GPU belongs to, which decides the drivers built for it. */
export const GPU_GROUP_FAMILY = {
  "adreno-740": "adreno-7xx",
  "adreno-650": "adreno-6xx",
} as const satisfies Record<GpuGroupId, GpuFamily>;

const repository = z.string().regex(/^[\dA-Za-z-]+\/[\w.-]+$/, 'must be "owner/name"');

export const consoleSchema = z.strictObject({
  id: slug,
  name: text,
});

export const playerSchema = z.strictObject({
  id: slug,
  name: text,
  kind: z.enum(["emulator", "native-port"]),
  consoles: z
    .array(slug)
    .min(1)
    .refine((consoles) => distinct(consoles), { error: "must not repeat" }),
  packages: z
    .array(androidPackage)
    .min(1)
    .refine((packages) => distinct(packages), { error: "must not repeat" }),
  renderers: z
    .array(z.enum(["vulkan", "opengl"]))
    .min(1)
    .refine((renderers) => distinct(renderers), { error: "renderers must not repeat" }),
  customDrivers: z
    .strictObject({
      steps: z.array(text).min(1),
      writtenFor: text,
    })
    .nullable(),
});

/**
 * Sorts a release's assets: the first rule whose pattern matches an asset's name leaves it
 * out, or narrows the GPU families it's built for.
 */
export const packageRuleSchema = z.union([
  z.strictObject({ match: text, skip: z.literal(true) }),
  z.strictObject({ match: text, gpuFamilies: z.array(z.enum(GPU_FAMILIES)).min(1) }),
]);
export type PackageRule = z.infer<typeof packageRuleSchema>;

export const driverSourceSchema = z.strictObject({
  id: slug,
  name: text,
  repository,
  gpuFamilies: z.array(z.enum(GPU_FAMILIES)).min(1),
  packageRules: z.array(packageRuleSchema).default([]),
});

/** Pages and the app open these links, so only https ones are taken. */
const httpsUrl = z.url({ protocol: /^https$/ });

/** One driver zip in a release, as GitHub lists it. */
export const driverPackageSchema = z.strictObject({
  name: text,
  url: httpsUrl,
  sizeBytes: z.int().nonnegative(),
  /** GitHub's SHA-256 of the asset, when it gives one. */
  sha256: z
    .string()
    .regex(/^[0-9a-f]{64}$/, "must be 64 lowercase hex digits")
    .nullable(),
  gpuFamilies: z.array(z.enum(GPU_FAMILIES)).min(1),
});
export type DriverPackage = z.infer<typeof driverPackageSchema>;

export const thorModelSchema = z.strictObject({
  id: slug,
  name: text,
  soc: text,
  gpu: text,
  gpuGroup: z.enum(GPU_GROUPS),
  ramGb: z.int().positive(),
});

/** A driver release found on GitHub. */
export const releaseSchema = z.strictObject({
  /** A label, as a session's release must be, so every release listed can be named. */
  tag: label,
  name: text,
  publishedAt: z.iso.datetime(),
  prerelease: z.boolean(),
  url: httpsUrl,
  packages: z.array(driverPackageSchema).default([]),
});
export type Release = z.infer<typeof releaseSchema>;

const gameSchema = z.strictObject({
  id: slug,
  title: text,
});

/** One console's games: titles only, with where they came from. */
export const gamesFileSchema = z.strictObject({
  source: text,
  games: z.array(gameSchema),
});

export const rawCatalogSchema = z.strictObject({
  consoles: z.array(consoleSchema),
  players: z.array(playerSchema),
  driverSources: z.array(driverSourceSchema),
  thorModels: z.array(thorModelSchema),
  /** Each console's games file, keyed by console id. */
  games: z.record(slug, gamesFileSchema).default({}),
});

/** A game on one console. */
const catalogGameSchema = gameSchema.extend({ console: slug });

/** The catalog as the nightly job publishes it: the raw catalog with its games in one list,
 *  and each source's releases. */
export const publishedCatalogSchema = rawCatalogSchema.omit({ games: true }).extend({
  generatedAt: z.iso.datetime(),
  games: z.array(catalogGameSchema),
  releases: z.record(slug, z.array(releaseSchema)),
});

export type Console = z.infer<typeof consoleSchema>;
export type Player = z.infer<typeof playerSchema>;
export type DriverSource = z.infer<typeof driverSourceSchema>;
export type ThorModel = z.infer<typeof thorModelSchema>;
export type Game = z.infer<typeof gameSchema>;
export type GamesFile = z.infer<typeof gamesFileSchema>;
export type RawCatalog = z.infer<typeof rawCatalogSchema>;

export type CatalogGame = z.infer<typeof catalogGameSchema>;

export type Catalog = Omit<RawCatalog, "games"> & { readonly games: CatalogGame[] };
export type PublishedCatalog = z.infer<typeof publishedCatalogSchema>;
