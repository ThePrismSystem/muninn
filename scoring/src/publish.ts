import { createHash } from "node:crypto";

import { datasetSchema, publishedCatalogSchema, scoreRuns, underclocked } from "@muninn/shared";

import { buildResults } from "./results.js";

import type {
  Catalog,
  Dataset,
  PublishedCatalog,
  Release,
  RunExport,
  ScoringConfig,
  Session,
} from "@muninn/shared";

const PSEUDONYM_LENGTH = 16;
const CSV_COLUMNS = [
  "session",
  "device",
  "submitted_at",
  "entry",
  "thor_model",
  "gpu_group",
  "console",
  "player",
  "player_version",
  "game",
  "driver",
  "target_fps",
  "performance_mode",
  "fan_setting",
  "underclocked",
  "glitches",
  "average_fps",
  "one_percent_low_fps",
  "stutters_per_minute",
  "run_score",
] as const;
const CSV_LINE_END = "\r\n";

/** The published name for a device: the start of the SHA-256 of its device key. */
export function devicePseudonym(deviceKey: string): string {
  return createHash("sha256").update(deviceKey).digest("hex").slice(0, PSEUDONYM_LENGTH);
}

type WithoutDeviceKey<T> = T extends unknown
  ? Omit<T, "deviceKey"> & { readonly device: string }
  : never;
type PublishedSession = WithoutDeviceKey<Session>;

function visible(runExport: RunExport): Session[] {
  const hidden = new Set(runExport.hiddenDevices);
  return runExport.sessions.filter(
    (session) => session.status === "accepted" && !hidden.has(session.deviceKey),
  );
}

/** Accepted sessions from visible devices, each device named by its pseudonym. */
export function publishedSessions(runExport: RunExport): PublishedSession[] {
  return visible(runExport).map((session): PublishedSession => {
    const { deviceKey, ...rest } = session;
    return { ...rest, device: devicePseudonym(deviceKey) };
  });
}

/** Text a spreadsheet would run as a formula. */
const FORMULA_START = /^[=+\-@\t\r]/;

function csvCell(value: string | number | boolean | null): string {
  const raw = value === null ? "" : String(value);
  const text = typeof value === "string" && FORMULA_START.test(raw) ? `'${raw}` : raw;
  return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
}

/** One row per run of each published session, as RFC 4180 CSV with a header row. */
export function runsCsv(runExport: RunExport, catalog: Catalog, config: ScoringConfig): string {
  const groupOf = new Map(catalog.thorModels.map((model) => [model.id, model.gpuGroup]));
  const rows = visible(runExport).flatMap((session) =>
    scoreRuns(session, config.runScoreWeights).map((run) => [
      session.id,
      devicePseudonym(session.deviceKey),
      session.submittedAt,
      session.entry,
      session.thorModel,
      groupOf.get(session.thorModel) ?? null,
      session.console,
      session.player,
      session.playerVersion,
      session.game,
      run.driver,
      session.targetFps,
      session.performanceMode,
      session.fanSetting,
      underclocked(session.clocks),
      run.glitches,
      run.averageFps,
      run.onePercentLowFps,
      run.stuttersPerMinute,
      run.score,
    ]),
  );
  return [CSV_COLUMNS, ...rows].map((row) => row.map(csvCell).join(",") + CSV_LINE_END).join("");
}

/** The scored dataset, checked against its schema. */
export function buildDataset(
  runExport: RunExport,
  catalog: Catalog,
  config: ScoringConfig,
  generatedAt: Date,
): Dataset {
  return datasetSchema.parse({
    formatVersion: 1,
    generatedAt: generatedAt.toISOString(),
    license: "CC-BY-4.0",
    config: { ...config, maintainerDevices: config.maintainerDevices.map(devicePseudonym) },
    results: buildResults(runExport, catalog, config),
  });
}

/** The catalog with each source's releases, checked against its schema. */
export function publishedCatalog(
  catalog: Catalog,
  releases: Readonly<Record<string, Release[]>>,
  generatedAt: Date,
): PublishedCatalog {
  return publishedCatalogSchema.parse({
    generatedAt: generatedAt.toISOString(),
    ...catalog,
    releases,
  });
}

/**
 * Leaves out sessions naming a custom release that its source never published. The app
 * only offers published releases, so these are made-up names, kept off the site.
 */
export function withKnownReleases(
  runExport: RunExport,
  releases: Readonly<Record<string, readonly Release[]>>,
): { runExport: RunExport; leftOut: number } {
  const known = (source: string, tag: string): boolean =>
    (releases[source] ?? []).some((release) => release.tag === tag);
  const sessions = runExport.sessions.filter((session) =>
    session.runs.every(
      (run) => run.driver.kind === "stock" || known(run.driver.source, run.driver.release),
    ),
  );
  return {
    runExport: { ...runExport, sessions },
    leftOut: runExport.sessions.length - sessions.length,
  };
}
