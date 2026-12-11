import { z } from "zod";

import { deviceKey, label, slug } from "../fields.js";

/** The panel's top refresh rate. No target can be faster. */
const MAX_TARGET_FPS = 120;

/** Most runs in one session: stock and every custom driver a player is likely to have. */
export const MAX_RUNS = 12;

export const GLITCH_ANSWERS = ["none", "minor", "major", "crashed"] as const;
export type GlitchAnswer = (typeof GLITCH_ANSWERS)[number];

/** accepted counts; held waits for the maintainer; hidden is left out for good. */
export const SESSION_STATUSES = ["accepted", "held", "hidden"] as const;
export type SessionStatus = (typeof SESSION_STATUSES)[number];

export const driverRefSchema = z.discriminatedUnion("kind", [
  z.strictObject({ kind: z.literal("stock"), version: label }),
  z.strictObject({ kind: z.literal("custom"), source: slug, release: label }),
]);
export type DriverRef = z.infer<typeof driverRefSchema>;

const runFields = {
  driver: driverRefSchema,
  order: z.int().nonnegative(),
  startTempC: z.number(),
  endTempC: z.number(),
  glitches: z.enum(GLITCH_ANSWERS),
};

/**
 * Whole nanoseconds, 0 or more, checked in one pass: a schema per element is many times
 * slower on the 86,400 frame times a 12-run session can carry.
 */
function isFrameTimes(value: unknown): value is number[] {
  return Array.isArray(value) && value.every((time) => Number.isSafeInteger(time) && time >= 0);
}

const recordedRunSchema = z.strictObject({
  ...runFields,
  /** Present times in nanoseconds from the start of the capture. */
  frameTimesNs: z.custom<number[]>(isFrameTimes, "must be whole nanoseconds, 0 or more"),
});

const typedRunSchema = z.strictObject({
  ...runFields,
  averageFps: z.number().nonnegative(),
  onePercentLowFps: z.number().nonnegative().nullable(),
});

/** The fields the app sends and signs. */
const submissionFields = {
  /** Lowercase, as Android's UUID.toString() gives it, so one session has one id. */
  id: z.uuid().regex(/^[0-9a-f-]+$/, "must be lowercase"),
  deviceKey,
  signedAt: z.iso.datetime(),
  thorModel: slug,
  gpu: label,
  androidBuild: label,
  console: slug,
  player: slug,
  playerVersion: label,
  renderer: z.literal("vulkan"),
  game: slug,
  targetFps: z.number().positive().max(MAX_TARGET_FPS),
  performanceMode: label,
  fanSetting: label,
};

/** The fields the Worker adds when it stores a submission. */
const storedFields = {
  submittedAt: z.iso.datetime(),
  status: z.enum(SESSION_STATUSES),
};

const recordedRuns = z.array(recordedRunSchema).min(2).max(MAX_RUNS);
const typedRuns = z.array(typedRunSchema).min(2).max(MAX_RUNS);

/** A session as the app sends it. Typed entry is its own flow, so the entry mode
 *  belongs to the whole session. */
export const submissionSchema = z.discriminatedUnion("entry", [
  z.strictObject({ ...submissionFields, entry: z.literal("recorded"), runs: recordedRuns }),
  z.strictObject({ ...submissionFields, entry: z.literal("typed"), runs: typedRuns }),
]);
export type Submission = z.infer<typeof submissionSchema>;

/** A stored session, as the Worker exports it. */
export const sessionSchema = z.discriminatedUnion("entry", [
  z.strictObject({
    ...submissionFields,
    ...storedFields,
    entry: z.literal("recorded"),
    runs: recordedRuns,
  }),
  z.strictObject({
    ...submissionFields,
    ...storedFields,
    entry: z.literal("typed"),
    runs: typedRuns,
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
