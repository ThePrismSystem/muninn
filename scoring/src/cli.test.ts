import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import {
  datasetSchema,
  gamesFileSchema,
  publishedCatalogSchema,
  runExportSchema,
} from "@muninn/shared";
import { afterEach, describe, expect, test } from "vitest";

import { type CliDeps, filesOverLimit, main } from "./cli.js";
import { device, heldRequest, runExport, typedSession } from "./testing/fixtures.js";

import type { HttpResponse } from "./releases.js";

const CATALOG = fileURLToPath(new URL("../../catalog", import.meta.url));
const CONFIG = fileURLToPath(new URL("../config.json", import.meta.url));
const PURPLE = "purple-turnip@v1";

const tempDirs: string[] = [];

afterEach(() => {
  for (const dir of tempDirs.splice(0)) {
    rmSync(dir, { recursive: true, force: true });
  }
});

function tempDir(): string {
  const dir = mkdtempSync(path.join(tmpdir(), "muninn-cli-"));
  tempDirs.push(dir);
  return dir;
}

function deps(): CliDeps & { readonly out: string[]; readonly errors: string[] } {
  const out: string[] = [];
  const errors: string[] = [];
  return {
    out,
    errors,
    fetcher: () =>
      Promise.resolve({
        ok: true,
        status: 200,
        headers: new Headers(),
        json: () => Promise.resolve([]),
        arrayBuffer: () => Promise.resolve(new ArrayBuffer(0)),
      }),
    env: {},
    now: () => new Date("2026-12-10T04:00:00.000Z"),
    stdout: (line) => out.push(line),
    stderr: (line) => errors.push(line),
  };
}

function readJson(file: string): unknown {
  return JSON.parse(readFileSync(file, "utf8"));
}

const V1_RELEASE = {
  tag: "v1",
  name: "v1",
  publishedAt: "2026-11-01T00:00:00Z",
  prerelease: false,
  url: "https://github.com/MrPurple666/purple-turnip/releases/tag/v1",
};

function buildArgs(dir: string): string[] {
  return [
    "build",
    "--export",
    path.join(dir, "export.json"),
    "--catalog",
    CATALOG,
    "--config",
    CONFIG,
    "--releases",
    path.join(dir, "releases.json"),
    "--out",
    path.join(dir, "out"),
  ];
}

function respond(body: unknown, status = 200): Promise<HttpResponse> {
  return Promise.resolve({
    ok: status < 400,
    status,
    headers: new Headers(),
    json: () => Promise.resolve(body),
    arrayBuffer: () => Promise.resolve(new ArrayBuffer(0)),
  });
}

interface Call {
  readonly method: string;
  readonly url: string;
  readonly authorization: string | undefined;
}

/** A fake API that records each call and answers from routes, keyed by "METHOD path". */
function fakeApi(
  routes: Readonly<Record<string, unknown>>,
  env: Readonly<Record<string, string>>,
  /** Routes that answer with an error status, keyed like routes. */
  errors: Readonly<Record<string, number>> = {},
): CliDeps & { readonly out: string[]; readonly errors: string[]; readonly calls: Call[] } {
  const base = deps();
  const calls: Call[] = [];
  return {
    ...base,
    calls,
    env,
    fetcher: (url, init) => {
      const method = init.method ?? "GET";
      calls.push({ method, url, authorization: init.headers.Authorization });
      const { pathname, search } = new URL(url);
      const key = `${method} ${pathname}${search}`;
      const status = errors[key];
      if (status !== undefined) {
        return respond({ error: "over_budget", message: "R2's share is used up." }, status);
      }
      return key in routes ? respond(routes[key]) : respond({ error: "not_found" }, 404);
    },
  };
}

const API = "https://api.test";
const EXPORT_ENV = { MUNINN_EXPORT_TOKEN: "export-token" };
const ADMIN_ENV = { MUNINN_ADMIN_TOKEN: "admin-token" };
const INTAKE_ENV = { ...EXPORT_ENV, MUNINN_INTAKE_TOKEN: "intake-token" };
const EMPTY_EXPORT = {
  "GET /v1/export/sessions?after=": { sessions: [], next: null },
  "GET /v1/export/hidden-devices": { hiddenDevices: [] },
};
const NO_PENDING = {
  "GET /v1/intake/pending?after=": { sessions: [], next: null },
  "GET /v1/intake/failures": { days: [] },
};
/** The published catalog the checks read releases from: only its releases matter here. */
function publishedCatalogFile(releases: Readonly<Record<string, readonly unknown[]>>): string {
  const file = path.join(tempDir(), "catalog.json");
  writeFileSync(file, JSON.stringify({ generatedAt: "2026-12-09T03:00:00.000Z", releases }));
  return file;
}

function intakeArgs(): string[] {
  const published = publishedCatalogFile({
    "purple-turnip": [{ ...V1_RELEASE, tag: "v25.1.0" }],
  });
  return [
    "intake",
    "--api",
    API,
    "--catalog",
    CATALOG,
    "--config",
    CONFIG,
    "--published",
    published,
  ];
}

describe("filesOverLimit", () => {
  test("names each file in a folder over the size limit", () => {
    const dir = tempDir();
    writeFileSync(path.join(dir, "small.json"), "12345");
    writeFileSync(path.join(dir, "big.json"), "12345678901");
    expect(filesOverLimit(dir, 10)).toEqual(["big.json (11 bytes)"]);
    expect(filesOverLimit(dir, 11)).toEqual([]);
  });
});

describe("main", () => {
  test("intake needs the intake token", async () => {
    const api = fakeApi({}, EXPORT_ENV);
    expect(await main(intakeArgs(), api)).toBe(2);
    expect(api.errors.join("\n")).toContain("set MUNINN_INTAKE_TOKEN to call the API");
  });

  test("intake prints what it checked", async () => {
    const api = fakeApi({ ...EMPTY_EXPORT, ...NO_PENDING }, INTAKE_ENV);
    expect(await main(intakeArgs(), api)).toBe(0);
    expect(api.out).toEqual(["Checked 0 session(s): 0 accepted, 0 held, 0 refused."]);
    expect(api.calls.find((call) => call.url.includes("/intake/"))?.authorization).toBe(
      "Bearer intake-token",
    );
  });

  test("intake prints the requests it moved and the ones still waiting", async () => {
    const moved = heldRequest(1, "dev.eden.eden_emulator");
    const waiting = heldRequest(2, "dev.eden.eden_emulator", { console: "3ds" });
    const api = fakeApi(
      {
        ...EMPTY_EXPORT,
        "GET /v1/export/sessions?after=": { sessions: [moved, waiting], next: null },
        ...NO_PENDING,
        [`POST /v1/intake/sessions/${moved.id}`]: { id: moved.id, status: "accepted" },
      },
      INTAKE_ENV,
    );
    expect(await main(intakeArgs(), api)).toBe(0);
    expect(api.out).toEqual([
      "Moved 1 request(s) to a catalog player.",
      `${waiting.id} still waits: player doesn't run this console`,
      "Checked 0 session(s): 0 accepted, 0 held, 0 refused.",
    ]);
  });

  test("intake prints the Worker's failures and exits 1 when uploads were refused lately", async () => {
    const failures = (days: unknown[]) =>
      fakeApi({ ...EMPTY_EXPORT, ...NO_PENDING, "GET /v1/intake/failures": { days } }, INTAKE_ENV);
    const older = failures([
      { day: "2026-12-08", kind: "upload_refused", count: 4 },
      { day: "2026-12-09", kind: "error", count: 2 },
    ]);
    expect(await main(intakeArgs(), older)).toBe(0);
    expect(older.out).toEqual([
      "Checked 0 session(s): 0 accepted, 0 held, 0 refused.",
      "Uploads refused for the R2 budget on 2026-12-08: 4.",
      "Worker errors on 2026-12-09: 2.",
    ]);
    const lately = failures([{ day: "2026-12-09", kind: "upload_refused", count: 1 }]);
    expect(await main(intakeArgs(), lately)).toBe(1);
    expect(lately.errors.join("\n")).toContain("refused uploads for the R2 budget");
  });

  test("intake exits 1 when a session fails", async () => {
    const id = "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11";
    const pending = { id, deviceKey: "a".repeat(64), submittedAt: "2026-12-10T12:00:00.000Z" };
    const api = fakeApi(
      {
        ...EMPTY_EXPORT,
        ...NO_PENDING,
        "GET /v1/intake/pending?after=": { sessions: [pending], next: null },
      },
      INTAKE_ENV,
    );
    expect(await main(intakeArgs(), api)).toBe(1);
    expect(api.out.some((line) => line.startsWith(`${id} failed:`))).toBe(true);
  });

  test("intake exits 1 when the R2 read budget stops it", async () => {
    const id = "00000000-0000-4000-8000-000000000002";
    const pending = { id, deviceKey: "a".repeat(64), submittedAt: "2026-12-10T12:00:00.000Z" };
    const api = fakeApi(
      {
        ...EMPTY_EXPORT,
        ...NO_PENDING,
        "GET /v1/intake/pending?after=": { sessions: [pending], next: null },
      },
      INTAKE_ENV,
      { [`GET /v1/intake/sessions/${id}/raw`]: 503 },
    );
    expect(await main(intakeArgs(), api)).toBe(1);
    expect(api.errors.join("\n")).toContain("the R2 read budget is used up");
  });

  test("build writes the dataset, sessions, runs and catalog", async () => {
    const dir = tempDir();
    const sessions = [1, 2, 3].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 44 },
        ],
      }),
    );
    const dropped = typedSession({
      device: device(4),
      thorModel: "thor-gone",
      runs: [
        { driver: "stock", fps: 40 },
        { driver: PURPLE, fps: 44 },
      ],
    });
    writeFileSync(path.join(dir, "export.json"), JSON.stringify(runExport([...sessions, dropped])));
    writeFileSync(
      path.join(dir, "releases.json"),
      JSON.stringify({ "purple-turnip": [V1_RELEASE] }),
    );
    const out = path.join(dir, "out");
    const io = deps();
    const code = await main(buildArgs(dir), io);
    expect(io.errors).toEqual([]);
    expect(code).toBe(0);
    expect(io.out).toContain(
      "Left 1 session on thor-gone out of the scores: the catalog has no such Thor model.",
    );
    for (const file of ["dataset.json", "sessions.json", "runs.csv", "catalog.json"]) {
      expect(existsSync(path.join(out, file))).toBe(true);
    }
    const dataset = datasetSchema.parse(readJson(path.join(out, "dataset.json")));
    expect(dataset.generatedAt).toBe("2026-12-10T04:00:00.000Z");
    expect(dataset.results[0]?.recommendation).toEqual({ kind: "driver", driver: PURPLE });
    const catalog = publishedCatalogSchema.parse(readJson(path.join(out, "catalog.json")));
    // A releases file from before packages were listed reads as releases with none.
    expect(catalog.releases).toEqual({ "purple-turnip": [{ ...V1_RELEASE, packages: [] }] });
    for (const file of ["dataset.json", "sessions.json", "runs.csv", "catalog.json"]) {
      const text = readFileSync(path.join(out, file), "utf8");
      for (const number of [1, 2, 3, 4]) {
        expect(text, file).not.toContain(device(number));
      }
    }
  });

  test("build publishes, then fails, when a run names a release nobody published", async () => {
    const dir = tempDir();
    const known = [1, 2, 3].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 44 },
        ],
      }),
    );
    const madeUp = typedSession({
      device: device(4),
      runs: [
        { driver: "stock", fps: 40 },
        { driver: "purple-turnip@totally-real", fps: 90 },
      ],
    });
    writeFileSync(path.join(dir, "export.json"), JSON.stringify(runExport([...known, madeUp])));
    writeFileSync(
      path.join(dir, "releases.json"),
      JSON.stringify({ "purple-turnip": [V1_RELEASE] }),
    );
    const io = deps();
    expect(await main(buildArgs(dir), io)).toBe(1);
    const published = readJson(path.join(dir, "out", "sessions.json")) as {
      id: string;
      runs: unknown[];
    }[];
    expect(published.map((session) => session.id).sort()).toEqual(
      [...known, madeUp].map((session) => session.id).sort(),
    );
    expect(published.find((session) => session.id === madeUp.id)?.runs).toHaveLength(1);
    for (const name of ["dataset.json", "sessions.json", "runs.csv"]) {
      expect(readFileSync(path.join(dir, "out", name), "utf8")).not.toContain("totally-real");
    }
    expect(io.errors.join("\n")).toContain(`Left out 1 run: ${madeUp.id} (purple-turnip)`);
  });

  test("export pages through the API and writes a run export", async () => {
    const [first, second, third] = [1, 2, 3].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 40 },
          { driver: PURPLE, fps: 44 },
        ],
      }),
    );
    const io = fakeApi(
      {
        "GET /v1/export/sessions?after=": { sessions: [first], next: first?.id },
        [`GET /v1/export/sessions?after=${first?.id ?? ""}`]: {
          sessions: [second],
          next: second?.id,
        },
        [`GET /v1/export/sessions?after=${second?.id ?? ""}`]: { sessions: [third], next: null },
        "GET /v1/export/hidden-devices": { hiddenDevices: [device(9)] },
      },
      EXPORT_ENV,
    );
    const out = path.join(tempDir(), "export.json");
    expect(await main(["export", "--api", API, "--out", out], io)).toBe(0);
    const written = runExportSchema.parse(readJson(out));
    expect(written.exportedAt).toBe("2026-12-10T04:00:00.000Z");
    expect(written.sessions.map((session) => session.id)).toEqual([
      first?.id,
      second?.id,
      third?.id,
    ]);
    expect(written.hiddenDevices).toEqual([device(9)]);
    expect(io.calls.every((call) => call.authorization === "Bearer export-token")).toBe(true);
    expect(io.out.join("\n")).toContain("3 sessions");
  });

  test("export fails naming the endpoint that refused it", async () => {
    const io = fakeApi({}, EXPORT_ENV);
    const out = path.join(tempDir(), "export.json");
    expect(await main(["export", "--api", API, "--out", out], io)).toBe(1);
    expect(io.errors.join("\n")).toContain("GET /v1/export/sessions");
    expect(io.errors.join("\n")).toContain("404");
    expect(existsSync(out)).toBe(false);
  });

  test("each moderation command calls its endpoint with the admin token", async () => {
    const id = "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11";
    const pseudonym = "0123456789abcdef";
    const io = fakeApi(
      {
        "GET /v1/admin/held": [
          {
            id,
            device: pseudonym,
            submittedAt: "2026-12-10T03:00:00Z",
            console: "switch",
            player: "eden-duo",
            app: null,
            game: "alpha-quest",
            pairs: [
              { a: PURPLE, b: "stock", logRatio: Math.log(4), medianLogRatio: Math.log(1.2) },
            ],
          },
        ],
        [`POST /v1/admin/sessions/${id}/approve`]: { id, status: "accepted" },
        [`POST /v1/admin/sessions/${id}/hide`]: { id, status: "hidden" },
        [`POST /v1/admin/devices/${pseudonym}/hide`]: { device: pseudonym, hidden: true },
        [`POST /v1/admin/devices/${pseudonym}/show`]: { device: pseudonym, hidden: false },
      },
      ADMIN_ENV,
    );
    const commands = [
      ["held", "--api", API],
      ["approve", "--api", API, "--session", id],
      ["hide-session", "--api", API, "--session", id],
      ["hide-device", "--api", API, "--device", pseudonym],
      ["show-device", "--api", API, "--device", pseudonym],
    ];
    for (const command of commands) {
      expect(await main(command, io)).toBe(0);
    }
    expect(io.errors).toEqual([]);
    expect(io.calls.map((call) => `${call.method} ${new URL(call.url).pathname}`)).toEqual([
      "GET /v1/admin/held",
      `POST /v1/admin/sessions/${id}/approve`,
      `POST /v1/admin/sessions/${id}/hide`,
      `POST /v1/admin/devices/${pseudonym}/hide`,
      `POST /v1/admin/devices/${pseudonym}/show`,
    ]);
    expect(io.calls.every((call) => call.authorization === "Bearer admin-token")).toBe(true);
    expect(io.out[0]).toContain(id);
    expect(io.out[0]).toContain("4.00");
    expect(io.out[0]).toContain("1.20");
    expect(io.out.slice(1)).toEqual([
      `${id} accepted`,
      `${id} hidden`,
      `${pseudonym} hidden`,
      `${pseudonym} shown`,
    ]);
  });

  test("held names the app of a session whose player the catalog lacks", async () => {
    const session = {
      id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11",
      device: "0123456789abcdef",
      submittedAt: "2026-12-10T03:00:00Z",
      console: "switch",
      player: "other",
      app: {
        package: "org.example.vita.next",
        name: "Vita Next",
        libraries: ["libhook_impl.so"],
      },
      game: "alpha-quest",
      pairs: [{ a: PURPLE, b: "stock", logRatio: 0, medianLogRatio: null }],
    };
    const io = fakeApi({ "GET /v1/admin/held": [session] }, ADMIN_ENV);
    expect(await main(["held", "--api", API], io)).toBe(0);
    expect(io.out[0]).toContain("switch/other (Vita Next, org.example.vita.next)/alpha-quest");
  });

  test("approving a hidden request prints that it's held again", async () => {
    const id = "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11";
    const answer = { [`POST /v1/admin/sessions/${id}/approve`]: { id, status: "held" } };
    const io = fakeApi(answer, ADMIN_ENV);
    expect(await main(["approve", "--api", API, "--session", id], io)).toBe(0);
    expect(io.out).toEqual([`${id} held`]);
  });

  test("requests counts the held apps, and propose reads the file it wrote", async () => {
    const dir = tempDir();
    const file = (name: string) => path.join(dir, name);
    const known = heldRequest(1, "org.example.vita.next");
    const unknown = heldRequest(2, "org.example.vita.next", {
      runs: known.runs.map((run, order) => ({
        ...run,
        driver: {
          kind: "custom",
          source: order === 0 ? "k11mch1" : "purple-turnip",
          release: "v0",
        },
      })),
    });
    writeFileSync(file("export.json"), JSON.stringify(runExport([known, unknown])));
    writeFileSync(
      file("releases.json"),
      JSON.stringify({ "purple-turnip": [{ ...V1_RELEASE, tag: "v25.1.0" }] }),
    );
    const io = deps();
    const args = ["--export", file("export.json"), "--releases", file("releases.json")];
    const out = ["--catalog", CATALOG, "--out", file("requests.json")];
    expect(await main(["requests", ...args, ...out], io)).toBe(0);
    expect(io.out).toEqual(["Wrote 1 requested app(s)."]);
    const written = readFileSync(file("requests.json"), "utf8");
    expect(written.trimEnd()).not.toContain("\n");
    expect(JSON.parse(written)).toMatchObject([{ package: "org.example.vita.next", devices: 1 }]);

    const propose = ["propose", "--requests", file("requests.json"), "--catalog", CATALOG];
    expect(await main(propose, io)).toBe(2);
    expect(io.errors.join("\n")).toContain("GITHUB_TOKEN");
    const pulls = "https://api.github.com/repos/o/r/pulls?state=all&per_page=100";
    const open = {
      state: "open",
      body: null,
      user: { login: "github-actions[bot]" },
      head: { ref: "bot/players-1-1", repo: { full_name: "o/r" } },
    };
    const github = fakeApi(
      { [`GET ${new URL(pulls).pathname}${new URL(pulls).search}`]: [open] },
      {
        GITHUB_TOKEN: "token",
        GITHUB_REPOSITORY: "o/r",
        GITHUB_SHA: "0".repeat(40),
        GITHUB_RUN_ID: "42",
        GITHUB_RUN_ATTEMPT: "1",
      },
    );
    expect(await main(propose, github)).toBe(0);
    expect(github.out).toEqual(["No pull request: an earlier pull request is still open."]);
  });

  test("API commands need their token and --api", async () => {
    const io = deps();
    expect(await main(["export", "--api", API, "--out", "export.json"], io)).toBe(2);
    expect(io.errors.join("\n")).toContain("MUNINN_EXPORT_TOKEN");
    expect(await main(["held", "--api", API], io)).toBe(2);
    expect(io.errors.join("\n")).toContain("MUNINN_ADMIN_TOKEN");
    expect(await main(["approve", "--session", "x"], { ...io, env: ADMIN_ENV })).toBe(2);
    expect(io.errors.join("\n")).toContain("--api is required");
  });

  test("releases keeps each release the published catalog lists that GitHub no longer does", async () => {
    const dir = tempDir();
    const out = path.join(dir, "releases.json");
    const published = publishedCatalogFile({ "purple-turnip": [V1_RELEASE], gone: [V1_RELEASE] });
    const args = ["releases", "--catalog", CATALOG, "--published", published, "--out", out];
    expect(await main(args, deps())).toBe(0);
    const releases = readJson(out) as Record<string, unknown[]>;
    expect(releases["purple-turnip"]).toEqual([{ ...V1_RELEASE, packages: [] }]);
    expect(Object.keys(releases)).not.toContain("gone");
  });

  test("releases names each release it skipped for its tag", async () => {
    const out = path.join(tempDir(), "releases.json");
    const bad = {
      tag_name: "v2\u0007",
      name: null,
      published_at: "2026-11-01T00:00:00Z",
      draft: false,
      prerelease: false,
      html_url: "https://github.com/MrPurple666/purple-turnip/releases/tag/v2",
    };
    const io = {
      ...deps(),
      fetcher: (url: string) => respond(url.includes("/MrPurple666/purple-turnip/") ? [bad] : []),
    };
    expect(await main(["releases", "--catalog", CATALOG, "--out", out], io)).toBe(0);
    expect(io.errors).toEqual([
      'Skipped purple-turnip\'s release "v2\\u0007": a tag must be 1 to 100 characters with no control or invisible ones.',
    ]);
  });

  test("intake needs the published catalog", async () => {
    const io = deps();
    expect(await main(["intake", "--api", API, "--catalog", CATALOG, "--config", CONFIG], io)).toBe(
      2,
    );
    expect(io.errors.join("\n")).toContain("--published is required");
  });

  test("releases writes what discovery finds", async () => {
    const dir = tempDir();
    const io = deps();
    const out = path.join(dir, "releases.json");
    expect(await main(["releases", "--catalog", CATALOG, "--out", out], io)).toBe(0);
    const releases = readJson(out);
    expect(Object.keys(releases as object)).toContain("purple-turnip");
  });

  test("games writes a games file from a DAT", async () => {
    const dir = tempDir();
    writeFileSync(
      path.join(dir, "test.dat"),
      '<datafile><game name="Alpha Quest (USA)"></game></datafile>',
    );
    const out = path.join(dir, "games.json");
    const code = await main(
      ["games", "--dat", path.join(dir, "test.dat"), "--source", "No-Intro: Test", "--out", out],
      deps(),
    );
    expect(code).toBe(0);
    expect(gamesFileSchema.parse(readJson(out))).toEqual({
      source: "No-Intro: Test",
      games: [{ id: "alpha-quest", title: "Alpha Quest" }],
    });
  });

  test("games reads a GameTDB database too", async () => {
    const dir = tempDir();
    writeFileSync(
      path.join(dir, "switchtdb.xml"),
      '<datafile><game name="Alpha (EN)"><locale lang="EN"><title>Alpha</title></locale></game></datafile>',
    );
    const out = path.join(dir, "games.json");
    const code = await main(
      ["games", "--gametdb", path.join(dir, "switchtdb.xml"), "--source", "GameTDB", "--out", out],
      deps(),
    );
    expect(code).toBe(0);
    expect(gamesFileSchema.parse(readJson(out)).games).toEqual([{ id: "alpha", title: "Alpha" }]);
  });

  test("games reads IGDB with the credentials from the environment", async () => {
    const dir = tempDir();
    const out = path.join(dir, "games.json");
    const io = {
      ...deps(),
      env: { IGDB_CLIENT_ID: "id", IGDB_CLIENT_SECRET: "secret" },
      fetcher: (url: string) =>
        respond(
          url.startsWith("https://id.twitch.tv/")
            ? { access_token: "token" }
            : [
                {
                  id: 1,
                  name: "Alpha",
                  release_dates: [{ id: 2, platform: 508, date: 1785801600 }],
                },
              ],
        ),
    };
    const code = await main(["games", "--igdb", "508", "--source", "IGDB: Test", "--out", out], io);
    expect(code).toBe(0);
    expect(gamesFileSchema.parse(readJson(out))).toEqual({
      source: "IGDB: Test",
      games: [{ id: "alpha", title: "Alpha" }],
    });
  });

  test("games --igdb needs the IGDB credentials", async () => {
    const args = ["games", "--igdb", "508", "--source", "x", "--out", "c.json"];
    const io = deps();
    expect(await main(args, io)).toBe(2);
    const blank = { ...deps(), env: { IGDB_CLIENT_ID: "", IGDB_CLIENT_SECRET: "" } };
    expect(await main(args, blank)).toBe(2);
    expect(io.errors.join("\n")).toContain("set IGDB_CLIENT_ID and IGDB_CLIENT_SECRET");
    expect(blank.errors.join("\n")).toContain("set IGDB_CLIENT_ID and IGDB_CLIENT_SECRET");
  });

  test("games --igdb takes a platform id", async () => {
    const io = { ...deps(), env: { IGDB_CLIENT_ID: "id", IGDB_CLIENT_SECRET: "secret" } };
    for (const platform of ["switch-2", "0"]) {
      const args = ["games", "--igdb", platform, "--source", "x", "--out", "c.json"];
      expect(await main(args, io)).toBe(2);
    }
    expect(io.errors.join("\n")).toContain("--igdb takes an IGDB platform id");
  });

  test("games takes exactly one source", async () => {
    const io = deps();
    const both = [
      "games",
      "--dat",
      "a.dat",
      "--gametdb",
      "b.xml",
      "--source",
      "x",
      "--out",
      "c.json",
    ];
    expect(await main(both, io)).toBe(2);
    expect(await main(["games", "--source", "x", "--out", "c.json"], io)).toBe(2);
    const datAndIgdb = [
      "games",
      "--dat",
      "a.dat",
      "--igdb",
      "508",
      "--source",
      "x",
      "--out",
      "c.json",
    ];
    expect(await main(datAndIgdb, io)).toBe(2);
    expect(io.errors.join("\n")).toContain("exactly one of --dat, --gametdb and --igdb");
  });

  test("an unknown command or option is a usage error", async () => {
    const io = deps();
    expect(await main(["publish"], io)).toBe(2);
    expect(await main([], io)).toBe(2);
    expect(await main(["games", "--dat"], io)).toBe(2);
    expect(await main(["games", "--color", "red"], io)).toBe(2);
    expect(await main(["releases", "--out", "releases.json"], io)).toBe(2);
    expect(io.errors.join("\n")).toContain("--catalog is required");
    expect(io.errors.join("\n")).toContain("Usage");
  });

  test("a missing export file fails naming it", async () => {
    const dir = tempDir();
    const io = deps();
    const missing = path.join(dir, "missing-export.json");
    const code = await main(
      [
        "build",
        "--export",
        missing,
        "--catalog",
        CATALOG,
        "--config",
        CONFIG,
        "--releases",
        missing,
        "--out",
        dir,
      ],
      io,
    );
    expect(code).toBe(1);
    expect(io.errors.join("\n")).toContain("missing-export.json");
  });
});
