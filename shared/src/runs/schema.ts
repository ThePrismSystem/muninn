import { z } from "zod";

import { androidPackage, deviceKey, distinct, label, sessionId, slug } from "../fields.js";

/** The panel's top refresh rate. No target can be faster. */
const MAX_TARGET_FPS = 120;

/** Most runs in one session: stock and every custom driver a player is likely to have. */
export const MAX_RUNS = 12;

export const GLITCH_ANSWERS = ["none", "minor", "major", "crashed"] as const;
export type GlitchAnswer = (typeof GLITCH_ANSWERS)[number];

/**
 * pending waits for the hourly check; accepted counts; held waits for the maintainer;
 * refused broke a rule; hidden is left out for good.
 */
export const SESSION_STATUSES = ["pending", "accepted", "held", "refused", "hidden"] as const;
export type SessionStatus = (typeof SESSION_STATUSES)[number];
/** The statuses of a checked session the export sends. */
export const EXPORTED_STATUSES = ["accepted", "held", "hidden"] as const;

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

const MAX_CORE = 15;
const MAX_CLUSTERS = 8;
const MAX_FAN_PERCENT = 100;

/** One CPU cluster's top frequency next to its stock top. Null when it couldn't be read. */
const cpuCapSchema = z
  .strictObject({
    /** The cluster's first core, as cpufreq numbers its policy. */
    firstCore: z.int().min(0).max(MAX_CORE),
    maxKhz: z.int().positive().nullable(),
    stockMaxKhz: z.int().positive(),
  })
  .refine((cap) => cap.maxKhz === null || cap.maxKhz <= cap.stockMaxKhz, {
    error: "must not be above the stock maximum",
    path: ["maxKhz"],
  });

const gpuCapSchema = z
  .strictObject({
    maxHz: z.int().positive().nullable(),
    stockMaxHz: z.int().positive(),
  })
  .refine((cap) => cap.maxHz === null || cap.maxHz <= cap.stockMaxHz, {
    error: "must not be above the stock maximum",
    path: ["maxHz"],
  });

/**
 * The CPU and GPU clock caps. `tuner` names the app and profile that set them; without one
 * they were read from Android's files, which move with heat and the performance mode.
 */
export const clockCapsSchema = z.strictObject({
  tuner: z.strictObject({ app: slug, profile: label }).nullable(),
  cpu: z
    .array(cpuCapSchema)
    .min(1)
    .max(MAX_CLUSTERS)
    .refine((caps) => distinct(caps, (cap) => cap.firstCore), {
      error: "must name each cluster once",
    }),
  gpu: gpuCapSchema.nullable(),
});
export type ClockCaps = z.infer<typeof clockCapsSchema>;

/**
 * Whether a tuning app capped any cluster or the GPU below stock. Null when no tuning app
 * read the caps, or none of them is known.
 */
export function underclocked(clocks: ClockCaps | null | undefined): boolean | null {
  if (!clocks?.tuner) return null;
  const caps = [
    ...clocks.cpu.map((cap) => [cap.maxKhz, cap.stockMaxKhz] as const),
    ...(clocks.gpu ? [[clocks.gpu.maxHz, clocks.gpu.stockMaxHz] as const] : []),
  ].filter((pair): pair is readonly [number, number] => pair[0] !== null);
  return caps.length === 0 ? null : caps.some(([max, stock]) => max < stock);
}

/** The player id of a session whose app the catalog lacks. */
export const OTHER_PLAYER = "other";

/** libadrenotools' hook libraries. An app that can load a custom driver ships one of the first two. */
export const DRIVER_LIBRARIES = [
  "libhook_impl.so",
  "libmain_hook.so",
  "libfile_redirect_hook.so",
  "libgsl_alloc_hook.so",
] as const;

/** An installed app the owner recorded, as Android describes it. */
export const requestedAppSchema = z.strictObject({
  package: androidPackage,
  name: label,
  /** The hook libraries Muninn found in its APKs. */
  libraries: z
    .array(z.enum(DRIVER_LIBRARIES))
    .min(1)
    .max(DRIVER_LIBRARIES.length)
    .refine((libraries) => distinct(libraries), { error: "must not repeat" }),
});
export type RequestedApp = z.infer<typeof requestedAppSchema>;

/** A session names an app when its player is OTHER_PLAYER, and only then. */
function appMatchesPlayer(session: { player: string; app?: RequestedApp | null }): boolean {
  return (session.player === OTHER_PLAYER) === ((session.app ?? null) !== null);
}
const APP_RULE = {
  error: "must be set for an app the catalog lacks, and only then",
  path: ["app"],
};

/** The fields the app sends and signs. */
const submissionFields = {
  /** Lowercase, as Android's UUID.toString() gives it, so one session has one id. */
  id: sessionId,
  deviceKey,
  signedAt: z.iso.datetime(),
  thorModel: slug,
  gpu: label,
  androidBuild: label,
  console: slug,
  player: slug,
  /** Set only when the player is OTHER_PLAYER. */
  app: requestedAppSchema.nullable().optional(),
  playerVersion: label,
  renderer: z.literal("vulkan"),
  game: slug,
  targetFps: z.number().positive().max(MAX_TARGET_FPS),
  performanceMode: label,
  fanSetting: label,
  /** The fan's speed when it is set to custom, as the Thor read it. */
  fanSpeedPercent: z.int().min(0).max(MAX_FAN_PERCENT).nullable().optional(),
  clocks: clockCapsSchema.nullable().optional(),
};

/** A recorded run as stored: its metrics, never its frame times. A run that couldn't be
 *  measured has none. */
const recordedMeasuredRunSchema = z.strictObject({
  ...runFields,
  averageFps: z.number().nonnegative().nullable(),
  onePercentLowFps: z.number().nonnegative().nullable(),
  stuttersPerMinute: z.number().nonnegative().nullable(),
});

/** A typed run as stored: what the owner typed. Only a recording counts stutters. */
const typedMeasuredRunSchema = z.strictObject({
  ...typedRunSchema.shape,
  stuttersPerMinute: z.null(),
});
export type MeasuredRun =
  z.infer<typeof recordedMeasuredRunSchema> | z.infer<typeof typedMeasuredRunSchema>;

/** The fields the Worker adds when it stores a submission. */
const storedFields = {
  submittedAt: z.iso.datetime(),
  status: z.enum(EXPORTED_STATUSES),
};

const recordedRuns = z.array(recordedRunSchema).min(2).max(MAX_RUNS);
const typedRuns = z.array(typedRunSchema).min(2).max(MAX_RUNS);

/** A session as the app sends it. Typed entry is its own flow, so the entry mode
 *  belongs to the whole session. */
export const submissionSchema = z
  .discriminatedUnion("entry", [
    z.strictObject({ ...submissionFields, entry: z.literal("recorded"), runs: recordedRuns }),
    z.strictObject({ ...submissionFields, entry: z.literal("typed"), runs: typedRuns }),
  ])
  .refine(appMatchesPlayer, APP_RULE);
export type Submission = z.infer<typeof submissionSchema>;

const recordedRecordFields = {
  ...submissionFields,
  entry: z.literal("recorded"),
  runs: z.array(recordedMeasuredRunSchema).min(2).max(MAX_RUNS),
};
const typedRecordFields = {
  ...submissionFields,
  entry: z.literal("typed"),
  runs: z.array(typedMeasuredRunSchema).min(2).max(MAX_RUNS),
};

/** A checked session as stored: the submission with each run's metrics in place of its
 *  frame times, which stay in R2. */
export const sessionRecordSchema = z
  .discriminatedUnion("entry", [
    z.strictObject(recordedRecordFields),
    z.strictObject(typedRecordFields),
  ])
  .refine(appMatchesPlayer, APP_RULE);
export type SessionRecord = z.infer<typeof sessionRecordSchema>;

/** A stored session, as the Worker exports it. */
export const sessionSchema = z
  .discriminatedUnion("entry", [
    z.strictObject({ ...recordedRecordFields, ...storedFields }),
    z.strictObject({ ...typedRecordFields, ...storedFields }),
  ])
  .refine(appMatchesPlayer, APP_RULE);
export type Session = z.infer<typeof sessionSchema>;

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

/** A driver id's source and release: null for stock, and an empty release for a bare source id.
 *  The app's driverIdParts in Names.kt reads ids the same way. */
export function driverIdParts(
  id: string,
): { readonly source: string; readonly release: string } | null {
  if (id === "stock") {
    return null;
  }
  const at = id.indexOf("@");
  return at === -1
    ? { source: id, release: "" }
    : { source: id.slice(0, at), release: id.slice(at + 1) };
}
