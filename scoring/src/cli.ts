import { mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { parseArgs } from "node:util";

import {
  gamesFileSchema,
  releaseSchema,
  receivedSchema,
  runExportSchema,
  scoringConfigSchema,
  type HeldSession,
  type Release,
  type WorkerFailures,
} from "@muninn/shared";
import { loadCatalog } from "@muninn/shared/node";
import { z } from "zod";

import { exportRuns, heldSessions, moderate, workerFailures, type ApiAccess } from "./api.js";
import { gamesFile, gamesFileJson, oneGameOneRom, parseDat, switchTdbTitles } from "./games.js";
import { igdbTitles, type IgdbCredentials } from "./igdb.js";
import { runIntake } from "./intake.js";
import { proposePlayers } from "./propose.js";
import {
  buildDataset,
  publishedCatalog,
  publishedSessions,
  runsCsv,
  withKnownReleases,
} from "./publish.js";
import { discoverReleases, keptReleases, type Fetcher } from "./releases.js";
import { playerRequestSchema, playerRequests } from "./requests.js";
import { droppedModels } from "./results.js";
import { ruleCatalog } from "./rules.js";

const USAGE = `Usage:
  score releases --catalog <dir> [--published <file>] --out <file>
  score build --export <file> --catalog <dir> --config <file> --releases <file> --out <dir>
  score games (--dat <file> | --gametdb <file> | --igdb <platform>) --source <text> --out <file>
                                     (IGDB_CLIENT_ID, IGDB_CLIENT_SECRET for --igdb)
  score requests --export <file> --catalog <dir> --releases <file> --out <file>
  score propose --requests <file> --catalog <dir>
                                     (GITHUB_TOKEN, GITHUB_REPOSITORY, GITHUB_SHA,
                                      GITHUB_RUN_ID, GITHUB_RUN_ATTEMPT)
  score export --api <url> --out <file>                 (MUNINN_EXPORT_TOKEN)
  score intake --api <url> --catalog <dir> --config <file> --published <file>
                                     (MUNINN_EXPORT_TOKEN, MUNINN_INTAKE_TOKEN)
  score held --api <url>                                (MUNINN_ADMIN_TOKEN)
  score approve|hide-session --api <url> --session <id> (MUNINN_ADMIN_TOKEN)
  score hide-device|show-device --api <url> --device <pseudonym> (MUNINN_ADMIN_TOKEN)`;

const OPTIONS = {
  api: { type: "string" },
  catalog: { type: "string" },
  config: { type: "string" },
  dat: { type: "string" },
  device: { type: "string" },
  export: { type: "string" },
  gametdb: { type: "string" },
  igdb: { type: "string" },
  out: { type: "string" },
  published: { type: "string" },
  releases: { type: "string" },
  requests: { type: "string" },
  session: { type: "string" },
  source: { type: "string" },
} as const;

const REQUIRED = {
  releases: ["catalog", "out"],
  build: ["export", "catalog", "config", "releases", "out"],
  games: ["source", "out"],
  requests: ["export", "catalog", "releases", "out"],
  propose: ["requests", "catalog"],
  export: ["api", "out"],
  intake: ["api", "catalog", "config", "published"],
  held: ["api"],
  approve: ["api", "session"],
  "hide-session": ["api", "session"],
  "hide-device": ["api", "device"],
  "show-device": ["api", "device"],
} as const;

/** What each moderation command calls, and what it prints when the answer has no status. */
const MODERATION = {
  approve: { option: "session", path: "sessions/{}/approve", done: "accepted" },
  "hide-session": { option: "session", path: "sessions/{}/hide", done: "hidden" },
  "hide-device": { option: "device", path: "devices/{}/hide", done: "hidden" },
  "show-device": { option: "device", path: "devices/{}/show", done: "shown" },
} as const;

type Command = keyof typeof REQUIRED;
type Options = Partial<Record<keyof typeof OPTIONS, string>>;

const releasesFileSchema = z.record(z.string(), z.array(releaseSchema));

/** The releases of a catalog.json the site published. Its other fields, and any field a
 *  release had then but has no longer, are ignored. */
const publishedReleasesSchema = z.object({
  releases: z.record(z.string(), z.array(z.object(releaseSchema.shape))),
});

function publishedReleases(file: string): Record<string, Release[]> {
  return publishedReleasesSchema.parse(readJson(file)).releases;
}

/** Workers static assets serve no file over 25 MiB. */
const ASSET_FILE_LIMIT = 26_214_400;

/** Each file in dir over limit bytes, with its size. */
export function filesOverLimit(dir: string, limit: number): string[] {
  return readdirSync(dir).flatMap((name) => {
    const { size } = statSync(path.join(dir, name));
    return size > limit ? [`${name} (${String(size)} bytes)`] : [];
  });
}

export interface CliDeps {
  readonly fetcher: Fetcher;
  readonly env: Readonly<Record<string, string | undefined>>;
  readonly now: () => Date;
  readonly stdout: (line: string) => void;
  readonly stderr: (line: string) => void;
}

class UsageError extends Error {}

function isCommand(value: string | undefined): value is Command {
  return value !== undefined && Object.hasOwn(REQUIRED, value);
}

function isModeration(command: Command): command is keyof typeof MODERATION {
  return Object.hasOwn(MODERATION, command);
}

function required(options: Options, name: keyof typeof OPTIONS): string {
  const value = options[name];
  if (value === undefined) {
    throw new UsageError(`--${name} is required`);
  }
  return value;
}

function access(options: Options, deps: CliDeps, tokenName: string): ApiAccess {
  const token = deps.env[tokenName];
  if (token === undefined || token === "") {
    throw new UsageError(`set ${tokenName} to call the API`);
  }
  return { base: required(options, "api"), token, fetcher: deps.fetcher };
}

/** The variables GitHub Actions sets for every step, and the token the workflow passes on. */
const workflowSchema = z.object({
  GITHUB_TOKEN: z.string().min(1),
  GITHUB_REPOSITORY: z.string().min(1),
  GITHUB_SHA: z.string().min(1),
  GITHUB_RUN_ID: z.string().min(1),
  GITHUB_RUN_ATTEMPT: z.string().min(1),
});

async function propose(options: Options, deps: CliDeps): Promise<string> {
  const workflow = workflowSchema.safeParse(deps.env);
  if (!workflow.success) {
    const missing = workflow.error.issues.map((issue) => issue.path.join("."));
    throw new UsageError(`set ${missing.join(", ")} to open a pull request`);
  }
  const dir = required(options, "catalog");
  const result = await proposePlayers({
    requests: z.array(playerRequestSchema).parse(readJson(required(options, "requests"))),
    catalog: loadCatalog(dir),
    playersFile: readFileSync(path.join(dir, "players.json"), "utf8"),
    repository: workflow.data.GITHUB_REPOSITORY,
    sha: workflow.data.GITHUB_SHA,
    run: `${workflow.data.GITHUB_RUN_ID}-${workflow.data.GITHUB_RUN_ATTEMPT}`,
    token: workflow.data.GITHUB_TOKEN,
    fetcher: deps.fetcher,
  });
  return "opened" in result ? `Opened ${result.opened}` : `No pull request: ${result.skipped}.`;
}

function igdbCredentials(deps: CliDeps): IgdbCredentials {
  const clientId = deps.env.IGDB_CLIENT_ID;
  const clientSecret = deps.env.IGDB_CLIENT_SECRET;
  if (
    clientId === undefined ||
    clientId === "" ||
    clientSecret === undefined ||
    clientSecret === ""
  ) {
    throw new UsageError("set IGDB_CLIENT_ID and IGDB_CLIENT_SECRET to read IGDB");
  }
  return { clientId, clientSecret };
}

/** The titles from whichever one source the options name. */
async function gameTitles(options: Options, deps: CliDeps): Promise<string[]> {
  const sources = [options.dat, options.gametdb, options.igdb].filter(
    (value) => value !== undefined,
  );
  if (sources.length !== 1) {
    throw new UsageError("games needs exactly one of --dat, --gametdb and --igdb");
  }
  if (options.dat !== undefined) {
    return oneGameOneRom(parseDat(readFileSync(options.dat, "utf8")));
  }
  if (options.gametdb !== undefined) {
    return switchTdbTitles(readFileSync(options.gametdb, "utf8"));
  }
  const platform = Number(options.igdb);
  if (!Number.isInteger(platform) || platform <= 0) {
    throw new UsageError("--igdb takes an IGDB platform id, a positive whole number");
  }
  return igdbTitles(deps.fetcher, igdbCredentials(deps), platform, deps.now());
}

function ratio(logRatio: number | null): string {
  return logRatio === null ? "none yet" : `x${Math.exp(logRatio).toFixed(2)}`;
}

const DAY_MS = 86_400_000;

function failureLine({ day, kind, count }: WorkerFailures["days"][number]): string {
  const what = kind === "error" ? "Worker errors" : "Uploads refused for the R2 budget";
  return `${what} on ${day}: ${String(count)}.`;
}

/** Whether the Worker turned uploads away for the budget today or yesterday (UTC). */
function refusedUploadsLately(failures: WorkerFailures, now: Date): boolean {
  const yesterday = new Date(now.getTime() - DAY_MS).toISOString().slice(0, "YYYY-MM-DD".length);
  return failures.days.some((entry) => entry.kind === "upload_refused" && entry.day >= yesterday);
}

function heldLine(session: HeldSession): string {
  const pairs = session.pairs
    .map(
      (pair) =>
        `${pair.a} vs ${pair.b} ${ratio(pair.logRatio)}, median ${ratio(pair.medianLogRatio)}`,
    )
    .join("; ");
  const app = session.app === null ? "" : ` (${session.app.name}, ${session.app.package})`;
  return `${session.id} ${session.device} ${session.console}/${session.player}${app}/${session.game}: ${pairs}`;
}

function readJson(file: string): unknown {
  return JSON.parse(readFileSync(file, "utf8"));
}

function writeJson(file: string, value: unknown, pretty: boolean): void {
  writeFileSync(file, `${JSON.stringify(value, null, pretty ? 2 : undefined)}\n`);
}

async function run(command: Command, options: Options, deps: CliDeps): Promise<void> {
  for (const name of REQUIRED[command]) {
    required(options, name);
  }
  if (command === "releases") {
    const catalog = loadCatalog(required(options, "catalog"));
    const found = await discoverReleases(
      catalog.driverSources,
      deps.fetcher,
      deps.env.GITHUB_TOKEN,
      (source, tag) => {
        deps.stderr(
          `Skipped ${source}'s release ${JSON.stringify(tag)}: a tag must be 1 to 100 characters with no control or invisible ones.`,
        );
      },
    );
    const releases =
      options.published === undefined
        ? found
        : keptReleases(found, publishedReleases(options.published));
    writeJson(required(options, "out"), releases, true);
    deps.stdout(`Wrote releases for ${String(catalog.driverSources.length)} driver sources.`);
    return;
  }
  if (command === "requests") {
    const { runExport } = withKnownReleases(
      runExportSchema.parse(readJson(required(options, "export"))),
      releasesFileSchema.parse(readJson(required(options, "releases"))),
    );
    const requests = playerRequests(runExport, loadCatalog(required(options, "catalog")));
    writeJson(required(options, "out"), requests, false);
    deps.stdout(`Wrote ${String(requests.length)} requested app(s).`);
    return;
  }
  if (command === "propose") {
    deps.stdout(await propose(options, deps));
    return;
  }
  if (command === "export") {
    const exported = await exportRuns(access(options, deps, "MUNINN_EXPORT_TOKEN"), deps.now());
    writeJson(required(options, "out"), exported, false);
    deps.stdout(`Wrote ${String(exported.sessions.length)} sessions.`);
    return;
  }
  if (command === "intake") {
    const exportAccess = access(options, deps, "MUNINN_EXPORT_TOKEN");
    const intakeAccess = access(options, deps, "MUNINN_INTAKE_TOKEN");
    const catalog = loadCatalog(required(options, "catalog"));
    const config = scoringConfigSchema.parse(readJson(required(options, "config")));
    const summary = await runIntake(
      exportAccess,
      intakeAccess,
      ruleCatalog(catalog, config, publishedReleases(required(options, "published"))),
      deps.now(),
    );
    if (summary.moved > 0) {
      deps.stdout(`Moved ${String(summary.moved)} request(s) to a catalog player.`);
    }
    for (const request of summary.waiting) {
      deps.stdout(`${request.id} still waits: ${request.reason}`);
    }
    const checked = summary.accepted + summary.held + summary.refused;
    deps.stdout(
      `Checked ${String(checked)} session(s): ${String(summary.accepted)} accepted, ${String(summary.held)} held, ${String(summary.refused)} refused.`,
    );
    for (const failure of summary.failed) {
      deps.stdout(`${failure.id} failed: ${failure.reason}`);
    }
    const failures = await workerFailures(intakeAccess);
    for (const entry of failures.days) {
      deps.stdout(failureLine(entry));
    }
    if (summary.outOfBudget) {
      throw new Error("Stopped: the R2 read budget is used up.");
    }
    if (summary.failed.length > 0) {
      throw new Error(`${String(summary.failed.length)} session(s) failed; they stay pending.`);
    }
    if (refusedUploadsLately(failures, deps.now())) {
      throw new Error(
        "The Worker refused uploads for the R2 budget in the last day. Free space or raise R2_BUDGET_PERCENT.",
      );
    }
    return;
  }
  if (command === "held") {
    const held = await heldSessions(access(options, deps, "MUNINN_ADMIN_TOKEN"));
    for (const session of held) {
      deps.stdout(heldLine(session));
    }
    if (held.length === 0) {
      deps.stdout("No sessions are held.");
    }
    return;
  }
  if (isModeration(command)) {
    const action = MODERATION[command];
    const target = required(options, action.option);
    const path = `/v1/admin/${action.path.replace("{}", encodeURIComponent(target))}`;
    const answer = await moderate(access(options, deps, "MUNINN_ADMIN_TOKEN"), path);
    const session = receivedSchema.safeParse(answer);
    deps.stdout(`${target} ${session.success ? session.data.status : action.done}`);
    return;
  }
  if (command === "games") {
    const titles = await gameTitles(options, deps);
    const file = gamesFileSchema.parse(gamesFile(titles, required(options, "source")));
    writeFileSync(required(options, "out"), gamesFileJson(file));
    deps.stdout(`Wrote ${String(file.games.length)} games.`);
    return;
  }
  const exported = runExportSchema.parse(readJson(required(options, "export")));
  const catalog = loadCatalog(required(options, "catalog"));
  const config = scoringConfigSchema.parse(readJson(required(options, "config")));
  const releases = releasesFileSchema.parse(readJson(required(options, "releases")));
  const { runExport, leftOut } = withKnownReleases(exported, releases);
  for (const { thorModel, sessions } of droppedModels(runExport, catalog)) {
    deps.stdout(
      `Left ${String(sessions)} session${sessions === 1 ? "" : "s"} on ${thorModel} out of the scores: the catalog has no such Thor model.`,
    );
  }
  const generatedAt = deps.now();
  const dataset = buildDataset(runExport, catalog, config, generatedAt);
  const published = publishedCatalog(catalog, releases, generatedAt);
  const out = required(options, "out");
  mkdirSync(out, { recursive: true });
  writeJson(path.join(out, "dataset.json"), dataset, true);
  writeJson(path.join(out, "catalog.json"), published, true);
  writeJson(path.join(out, "sessions.json"), publishedSessions(runExport), false);
  writeFileSync(path.join(out, "runs.csv"), runsCsv(runExport, catalog, config));
  const oversized = filesOverLimit(out, ASSET_FILE_LIMIT);
  if (oversized.length > 0) {
    throw new Error(
      `The site can't serve files over 25 MiB: ${oversized.join(", ")}. Split them before publishing.`,
    );
  }
  deps.stdout(`Wrote the dataset for ${String(dataset.results.length)} players to ${out}.`);
  if (leftOut.length > 0) {
    const runs = leftOut.map((run) => `${run.session} (${run.source})`).join(", ");
    throw new Error(
      `Left out ${String(leftOut.length)} run${leftOut.length === 1 ? "" : "s"}: ${runs}. Their releases are in neither GitHub's list nor the published catalog's, which the hourly check should have refused.`,
    );
  }
}

/** Runs one command. Returns 0 when done, 1 when it failed, 2 for a usage error. */
export async function main(argv: readonly string[], deps: CliDeps): Promise<number> {
  const [command, ...rest] = argv;
  try {
    if (!isCommand(command)) {
      throw new UsageError(command === undefined ? "no command" : `unknown command "${command}"`);
    }
    let options: Options;
    try {
      options = parseArgs({ args: rest, options: OPTIONS, strict: true }).values;
    } catch (error) {
      throw new UsageError(error instanceof Error ? error.message : String(error));
    }
    await run(command, options, deps);
    return 0;
  } catch (error) {
    if (error instanceof UsageError) {
      deps.stderr(`${error.message}\n${USAGE}`);
      return 2;
    }
    deps.stderr(error instanceof Error ? error.message : String(error));
    return 1;
  }
}

const entry = process.argv[1];
if (entry !== undefined && import.meta.url === pathToFileURL(entry).href) {
  process.exitCode = await main(process.argv.slice(2), {
    fetcher: (url, init) => fetch(url, init),
    env: process.env,
    now: () => new Date(),
    stdout: (line) => process.stdout.write(`${line}\n`),
    stderr: (line) => process.stderr.write(`${line}\n`),
  });
}
