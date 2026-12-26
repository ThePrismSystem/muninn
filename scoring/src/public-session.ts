import { createHash } from "node:crypto";

import {
  CUSTOM_FAN,
  FAN_SETTINGS,
  PERFORMANCE_MODES,
  TUNER_PROFILES,
  publishedBuild,
  publishedGpu,
  publishedStockVersion,
  devicePseudonym as pseudonymSchema,
  publishedVersion,
  type DeviceKey,
  type DevicePseudonym,
  type Session,
} from "@muninn/shared";

import type { z } from "zod";

const PSEUDONYM_LENGTH = 16;

/** The published name for a device: the start of the SHA-256 of its device key. */
export function devicePseudonym(deviceKey: DeviceKey): DevicePseudonym {
  return pseudonymSchema.parse(
    createHash("sha256").update(deviceKey).digest("hex").slice(0, PSEUDONYM_LENGTH),
  );
}

type Run = Session["runs"][number];
type Clocks = NonNullable<Session["clocks"]>;

type PublicDriver =
  | { readonly kind: "stock"; readonly version: string | null }
  | Extract<Run["driver"], { kind: "custom" }>;

type PublicRun = Omit<Run, "driver"> & { readonly driver: PublicDriver };

export type PublicClocks = Omit<Clocks, "tuner"> & {
  readonly tuner: {
    readonly app: string;
    readonly profile: (typeof TUNER_PROFILES)[number] | null;
  } | null;
};

/** A session as every published file shows it. */
export interface PublicSession {
  readonly id: string;
  readonly device: DevicePseudonym;
  readonly submittedAt: string;
  readonly status: Session["status"];
  readonly entry: Session["entry"];
  readonly thorModel: string;
  readonly gpu: string | null;
  readonly androidBuild: string | null;
  readonly console: string;
  readonly player: string;
  readonly playerVersion: string | null;
  readonly renderer: Session["renderer"];
  readonly game: string;
  readonly targetFps: number;
  readonly performanceMode: (typeof PERFORMANCE_MODES)[number] | null;
  readonly fanSetting: (typeof FAN_SETTINGS)[number] | null;
  /** Only with the Custom fan setting. */
  readonly fanSpeedPercent: number | null;
  readonly clocks: PublicClocks | null;
  readonly runs: readonly PublicRun[];
}

/** The value when it's one of the known ones, else null. */
function known<T extends string>(values: readonly T[], value: string): T | null {
  return values.find((candidate) => candidate === value) ?? null;
}

/** The value when it matches the pattern, else null. */
function matching(pattern: z.ZodType<string>, value: string): string | null {
  const result = pattern.safeParse(value);
  return result.success ? result.data : null;
}

function publicDriver(driver: Run["driver"]): PublicDriver {
  return driver.kind === "stock"
    ? { kind: "stock", version: matching(publishedStockVersion, driver.version) }
    : driver;
}

function publicClocks(clocks: Session["clocks"]): PublicClocks | null {
  if (!clocks) {
    return null;
  }
  const tuner = clocks.tuner && {
    app: clocks.tuner.app,
    profile: known(TUNER_PROFILES, clocks.tuner.profile),
  };
  return { ...clocks, tuner };
}

/**
 * A session with only the fields published files carry. The phone sends its settings,
 * versions and device names as free text, so each keeps only a value Muninn recognizes and
 * is null otherwise.
 */
export function publicSession(session: Session): PublicSession {
  const fanSetting = known(FAN_SETTINGS, session.fanSetting);
  return {
    id: session.id,
    device: devicePseudonym(session.deviceKey),
    submittedAt: session.submittedAt,
    status: session.status,
    entry: session.entry,
    thorModel: session.thorModel,
    gpu: matching(publishedGpu, session.gpu),
    androidBuild: matching(publishedBuild, session.androidBuild),
    console: session.console,
    player: session.player,
    playerVersion: matching(publishedVersion, session.playerVersion),
    renderer: session.renderer,
    game: session.game,
    targetFps: session.targetFps,
    performanceMode: known(PERFORMANCE_MODES, session.performanceMode),
    fanSetting,
    fanSpeedPercent: fanSetting === CUSTOM_FAN ? (session.fanSpeedPercent ?? null) : null,
    clocks: publicClocks(session.clocks),
    runs: session.runs.map((run) => ({ ...run, driver: publicDriver(run.driver) })),
  };
}
