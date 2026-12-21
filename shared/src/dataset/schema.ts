import { z } from "zod";

import { GPU_GROUPS } from "../catalog/schema.js";
import { devicePseudonym, slug, text } from "../fields.js";
import {
  FAN_SETTINGS,
  PERFORMANCE_MODES,
  TUNER_PROFILES,
  publishedVersion,
} from "../runs/settings.js";

import { scoringConfigSchema } from "./config.js";

const count = z.int().nonnegative();
const fps = z.number().nonnegative().nullable();
const MAX_PERCENT = 100;

const sharedDriverFields = {
  /** "stock" or "<source>@<release>". */
  driver: text,
  /** Against stock: 0.12 means 12% faster. Null when not linked to stock. */
  percent: z.number().nullable(),
  ranked: z.boolean(),
  forThisGpu: z.boolean(),
  devices: count,
  models: z.array(slug),
  maintainerTested: z.boolean(),
  unverified: z.boolean(),
};

const gameDriverResultSchema = z.strictObject({
  ...sharedDriverFields,
  flagged: z.boolean(),
  minorGlitchDevices: count,
  averageFps: fps,
  onePercentLowFps: fps,
  stuttersPerMinute: fps,
});
export type GameDriverResult = z.infer<typeof gameDriverResultSchema>;

/**
 * A player's fastest run of one game and the settings its session used. It names no device
 * or session, and a setting that isn't one Muninn knows is null.
 */
const topRunSchema = z.strictObject({
  driver: text,
  averageFps: z.number().positive(),
  onePercentLowFps: fps,
  stuttersPerMinute: fps,
  glitches: z.enum(["none", "minor"]),
  entry: z.enum(["recorded", "typed"]),
  submittedAt: z.iso.datetime(),
  thorModel: slug,
  targetFps: z.number().positive(),
  playerVersion: publishedVersion.nullable(),
  performanceMode: z.enum(PERFORMANCE_MODES).nullable(),
  fanSetting: z.enum(FAN_SETTINGS).nullable(),
  /** Only with the Custom fan setting. */
  fanSpeedPercent: z.int().min(0).max(MAX_PERCENT).nullable(),
  /** ClusterTune's caps. Caps read from Android move with heat, so they aren't here. */
  tuning: z
    .strictObject({
      profile: z.enum(TUNER_PROFILES).nullable(),
      /** Each CPU cluster's top clock, in core order. */
      cpuMaxKhz: z.array(z.int().positive().nullable()).min(1),
      gpuMaxHz: z.int().positive().nullable(),
    })
    .nullable(),
});
export type TopRun = z.infer<typeof topRunSchema>;

const driverSummarySchema = z.strictObject({
  ...sharedDriverFields,
  /** The games where this driver is ranked; its percent is their geometric mean. */
  games: count,
  flaggedGames: z.array(slug),
});
export type DriverSummary = z.infer<typeof driverSummarySchema>;

const recommendationSchema = z.discriminatedUnion("kind", [
  z.strictObject({ kind: z.literal("driver"), driver: text }),
  z.strictObject({ kind: z.literal("stock") }),
  z.strictObject({ kind: z.literal("none") }),
]);
export type Recommendation = z.infer<typeof recommendationSchema>;

const playerResultSchema = z.strictObject({
  gpuGroup: z.enum(GPU_GROUPS),
  console: slug,
  player: slug,
  recommendation: recommendationSchema,
  drivers: z.array(driverSummarySchema),
  games: z.array(
    z.strictObject({
      game: slug,
      drivers: z.array(gameDriverResultSchema),
      topRun: topRunSchema.nullable(),
    }),
  ),
});
export type PlayerResult = z.infer<typeof playerResultSchema>;

/** The scored results, published every night under CC BY 4.0. */
export const datasetSchema = z.strictObject({
  formatVersion: z.literal(1),
  generatedAt: z.iso.datetime(),
  license: z.literal("CC-BY-4.0"),
  /** The settings used, with maintainer devices named by their pseudonyms. */
  config: scoringConfigSchema.extend({ maintainerDevices: z.array(devicePseudonym) }),
  results: z.array(playerResultSchema),
});
export type Dataset = z.infer<typeof datasetSchema>;
