import { datasetSchema, publishedCatalogSchema, scoreRuns, underclocked } from "@muninn/shared";

import { publicSession, type PublicSession } from "./public-session.js";
import { buildResults } from "./results.js";

import type {
  Catalog,
  Dataset,
  MeasuredRun,
  PublishedCatalog,
  Release,
  RunExport,
  ScoringConfig,
  Session,
} from "@muninn/shared";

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

function visible(runExport: RunExport): Session[] {
  const hidden = new Set(runExport.hiddenDevices);
  return runExport.sessions.filter(
    (session) => session.status === "accepted" && !hidden.has(session.deviceKey),
  );
}

/** Accepted sessions from visible devices, as every published file shows them. */
export function publishedSessions(runExport: RunExport): PublicSession[] {
  return visible(runExport).map(publicSession);
}

/** Text a spreadsheet would run as a formula. */
const FORMULA_START = /^[=+\-@\t\r]/;

/** One CSV cell: quoted where needed, and never read by a spreadsheet as a formula. */
export function csvCell(value: string | number | boolean | null): string {
  const raw = value === null ? "" : String(value);
  const text = typeof value === "string" && FORMULA_START.test(raw) ? `'${raw}` : raw;
  return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
}

/** One row per run of each published session, as RFC 4180 CSV with a header row. */
export function runsCsv(runExport: RunExport, catalog: Catalog, config: ScoringConfig): string {
  const groupOf = new Map(catalog.thorModels.map((model) => [model.id, model.gpuGroup]));
  const rows = visible(runExport).flatMap((session) => {
    const shown = publicSession(session);
    return scoreRuns(session, config.runScoreWeights).map((run) => [
      shown.id,
      shown.device,
      shown.submittedAt,
      shown.entry,
      shown.thorModel,
      groupOf.get(shown.thorModel) ?? null,
      shown.console,
      shown.player,
      shown.playerVersion,
      shown.game,
      run.driver,
      shown.targetFps,
      shown.performanceMode,
      shown.fanSetting,
      underclocked(session.clocks),
      run.glitches,
      run.averageFps,
      run.onePercentLowFps,
      run.stuttersPerMinute,
      run.score,
    ]);
  });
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
    config,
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

/** A run left out of the published files: its session, and the source it named. */
export interface LeftOutRun {
  readonly session: string;
  readonly source: string;
}

/**
 * Leaves out each run naming a custom release its source never published, and a session
 * with no run left. The hourly check refuses these and releases are kept once seen, so a
 * left-out run means something upstream went wrong.
 */
export function withKnownReleases(
  runExport: RunExport,
  releases: Readonly<Record<string, readonly Release[]>>,
): { runExport: RunExport; leftOut: LeftOutRun[] } {
  const leftOut: LeftOutRun[] = [];
  const sessions = runExport.sessions.flatMap((session) => {
    const known = ({ driver }: MeasuredRun): boolean => {
      if (
        driver.kind === "stock" ||
        (releases[driver.source] ?? []).some((release) => release.tag === driver.release)
      ) {
        return true;
      }
      leftOut.push({ session: session.id, source: driver.source });
      return false;
    };
    // The branches match, but each keeps its own kind of run, so a typed session stays typed.
    const kept: Session =
      session.entry === "typed"
        ? { ...session, runs: session.runs.filter(known) }
        : { ...session, runs: session.runs.filter(known) };
    return kept.runs.length === 0 ? [] : [kept];
  });
  return { runExport: { ...runExport, sessions }, leftOut };
}
