import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { parseArgs } from "node:util";

import {
  gamesFileSchema,
  releaseSchema,
  runExportSchema,
  scoringConfigSchema,
} from "@muninn/shared";
import { loadCatalog } from "@muninn/shared/node";
import { z } from "zod";

import { gamesFile, gamesFileJson, oneGameOneRom, parseDat, switchTdbTitles } from "./games.js";
import { buildDataset, publishedCatalog, publishedSessions, runsCsv } from "./publish.js";
import { discoverReleases, type Fetcher } from "./releases.js";

const USAGE = `Usage:
  score releases --catalog <dir> --out <file>
  score build --export <file> --catalog <dir> --config <file> --releases <file> --out <dir>
  score games (--dat <file> | --gametdb <file>) --source <text> --out <file>`;

const OPTIONS = {
  catalog: { type: "string" },
  config: { type: "string" },
  dat: { type: "string" },
  export: { type: "string" },
  gametdb: { type: "string" },
  out: { type: "string" },
  releases: { type: "string" },
  source: { type: "string" },
} as const;

const REQUIRED = {
  releases: ["catalog", "out"],
  build: ["export", "catalog", "config", "releases", "out"],
  games: ["source", "out"],
} as const;

type Command = keyof typeof REQUIRED;
type Options = Partial<Record<keyof typeof OPTIONS, string>>;

const releasesFileSchema = z.record(z.string(), z.array(releaseSchema));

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

function required(options: Options, name: keyof typeof OPTIONS): string {
  const value = options[name];
  if (value === undefined) {
    throw new UsageError(`--${name} is required`);
  }
  return value;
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
    const releases = await discoverReleases(
      catalog.driverSources,
      deps.fetcher,
      deps.env.GITHUB_TOKEN,
    );
    writeJson(required(options, "out"), releases, true);
    deps.stdout(`Wrote releases for ${String(catalog.driverSources.length)} driver sources.`);
    return;
  }
  if (command === "games") {
    if ((options.dat === undefined) === (options.gametdb === undefined)) {
      throw new UsageError("games needs exactly one of --dat and --gametdb");
    }
    const titles =
      options.dat === undefined
        ? switchTdbTitles(readFileSync(required(options, "gametdb"), "utf8"))
        : oneGameOneRom(parseDat(readFileSync(options.dat, "utf8")));
    const file = gamesFileSchema.parse(gamesFile(titles, required(options, "source")));
    writeFileSync(required(options, "out"), gamesFileJson(file));
    deps.stdout(`Wrote ${String(file.games.length)} games.`);
    return;
  }
  const runExport = runExportSchema.parse(readJson(required(options, "export")));
  const catalog = loadCatalog(required(options, "catalog"));
  const config = scoringConfigSchema.parse(readJson(required(options, "config")));
  const releases = releasesFileSchema.parse(readJson(required(options, "releases")));
  const generatedAt = deps.now();
  const dataset = buildDataset(runExport, catalog, config, generatedAt);
  const published = publishedCatalog(catalog, releases, generatedAt);
  const out = required(options, "out");
  mkdirSync(out, { recursive: true });
  writeJson(path.join(out, "dataset.json"), dataset, true);
  writeJson(path.join(out, "catalog.json"), published, true);
  writeJson(path.join(out, "sessions.json"), publishedSessions(runExport), false);
  writeFileSync(path.join(out, "runs.csv"), runsCsv(runExport, catalog, config));
  deps.stdout(`Wrote the dataset for ${String(dataset.results.length)} players to ${out}.`);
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
