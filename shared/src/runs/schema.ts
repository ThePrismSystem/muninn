import { z } from "zod";

import { deviceKey, slug, text } from "../fields.js";

/** The panel's top refresh rate. No target can be faster. */
const MAX_TARGET_FPS = 120;

export const GLITCH_ANSWERS = ["none", "minor", "major", "crashed"] as const;
export type GlitchAnswer = (typeof GLITCH_ANSWERS)[number];

/** accepted counts; held waits for the maintainer; hidden is left out for good. */
export const SESSION_STATUSES = ["accepted", "held", "hidden"] as const;

export const driverRefSchema = z.discriminatedUnion("kind", [
  z.strictObject({ kind: z.literal("stock"), version: text }),
  z.strictObject({ kind: z.literal("custom"), source: slug, release: text }),
]);
export type DriverRef = z.infer<typeof driverRefSchema>;

const runFields = {
  driver: driverRefSchema,
  order: z.int().nonnegative(),
  startTempC: z.number(),
  endTempC: z.number(),
  glitches: z.enum(GLITCH_ANSWERS),
};

const recordedRunSchema = z.strictObject({
  ...runFields,
  /** Present times in nanoseconds from the start of the capture. */
  frameTimesNs: z.array(z.int().nonnegative()),
});

const typedRunSchema = z.strictObject({
  ...runFields,
  averageFps: z.number().nonnegative(),
  onePercentLowFps: z.number().nonnegative().nullable(),
});

const sessionFields = {
  id: z.uuid(),
  deviceKey,
  submittedAt: z.iso.datetime(),
  status: z.enum(SESSION_STATUSES),
  thorModel: slug,
  gpu: text,
  androidBuild: text,
  console: slug,
  player: slug,
  playerVersion: text,
  renderer: z.literal("vulkan"),
  game: slug,
  targetFps: z.number().positive().max(MAX_TARGET_FPS),
  performanceMode: text,
  fanSetting: text,
};

/** A stored session, as the Worker exports it. Typed entry is its own flow, so the
 *  entry mode belongs to the whole session. */
export const sessionSchema = z.discriminatedUnion("entry", [
  z.strictObject({
    ...sessionFields,
    entry: z.literal("recorded"),
    runs: z.array(recordedRunSchema).min(2),
  }),
  z.strictObject({
    ...sessionFields,
    entry: z.literal("typed"),
    runs: z.array(typedRunSchema).min(2),
  }),
]);
export type Session = z.infer<typeof sessionSchema>;
export type RecordedSession = Extract<Session, { entry: "recorded" }>;
export type TypedSession = Extract<Session, { entry: "typed" }>;

export const runExportSchema = z.strictObject({
  exportedAt: z.iso.datetime(),
  sessions: z.array(sessionSchema),
  hiddenDevices: z.array(deviceKey),
});
export type RunExport = z.infer<typeof runExportSchema>;

/** "stock", or "<source>@<release>" for a custom driver. */
export function driverId(ref: DriverRef): string {
  return ref.kind === "stock" ? "stock" : `${ref.source}@${ref.release}`;
}
