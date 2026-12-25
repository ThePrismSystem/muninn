import { readFileSync } from "node:fs";

import { describe, expect, test } from "vitest";
import { z } from "zod";

import { proposePlayers } from "./propose.js";
import { testCatalog } from "./testing/fixtures.js";

import type { HttpResponse } from "./releases.js";
import type { PlayerRequest } from "./requests.js";

const REPOSITORY = "ThePrismSystem/muninn";
const REPO_API = `https://api.github.com/repos/${REPOSITORY}`;
const SHA = "0123456789abcdef0123456789abcdef01234567";
const BRANCH = "bot/players-42-1";
const PULL_URL = "https://github.com/ThePrismSystem/muninn/pull/99";
const PLAYERS = readFileSync(new URL("../../catalog/players.json", import.meta.url), "utf8");

const vita: PlayerRequest = {
  package: "org.example.vita.next",
  name: "Vita Next",
  consoles: ["switch"],
  versions: ["0.9.2"],
  devices: 2,
  sessions: 3,
};

interface Pull {
  readonly state?: string;
  readonly body?: string | null;
  readonly ref?: string;
  readonly from?: string | null;
  readonly author?: string;
}

function pull(change: Pull = {}) {
  const from = change.from === undefined ? REPOSITORY : change.from;
  return {
    state: change.state ?? "closed",
    body: change.body === undefined ? "<!-- package: org.example.vita.next -->" : change.body,
    user: { login: change.author ?? "github-actions[bot]" },
    head: {
      ref: change.ref ?? "bot/players-7-1",
      repo: from === null ? null : { full_name: from },
    },
  };
}

interface FakeGithub {
  /** The pull request list, page by page. */
  readonly pulls?: readonly (readonly ReturnType<typeof pull>[])[];
  /** Status codes to answer instead, by "METHOD url". */
  readonly fail?: Readonly<Record<string, number>>;
  readonly graphqlErrors?: readonly { readonly message: string }[];
  /** POST /pulls opens the pull request, then its answer is lost. */
  readonly answerLost?: boolean;
}

/** The query that finds the pull request on the job's branch. */
const ON_BRANCH = `GET ${REPO_API}/pulls?head=${encodeURIComponent(`ThePrismSystem:${BRANCH}`)}&state=all`;

function fakeGithub(options: FakeGithub = {}) {
  const calls: { call: string; body: unknown; authorization: string | undefined }[] = [];
  const opened: { html_url: string }[] = [];
  const answer = (status: number, body: unknown, link: string | null = null): HttpResponse => ({
    ok: status < 400,
    status,
    headers: { get: (name) => (name === "Link" ? link : null) },
    json: () => Promise.resolve(body),
    arrayBuffer: () => Promise.reject(new Error("not used")),
  });
  const fetcher = (
    url: string,
    init: { method?: string; headers: Record<string, string>; body?: string },
  ): Promise<HttpResponse> => {
    const call = `${init.method ?? "GET"} ${url}`;
    calls.push({
      call,
      body: init.body === undefined ? null : JSON.parse(init.body),
      authorization: init.headers.Authorization,
    });
    const failed = options.fail?.[call];
    if (failed !== undefined) {
      return Promise.resolve(answer(failed, { message: "no" }));
    }
    if (call === ON_BRANCH) {
      return Promise.resolve(answer(200, opened));
    }
    if (call === `POST ${REPO_API}/pulls`) {
      opened.push({ html_url: PULL_URL });
      if (options.answerLost === true) {
        return Promise.reject(new TypeError("fetch failed"));
      }
    }
    if (url.startsWith(`${REPO_API}/pulls?`)) {
      const page = Number(new URL(url).searchParams.get("page") ?? "1");
      const pages = options.pulls ?? [[]];
      const next = `<${REPO_API}/pulls?state=all&per_page=100&page=${String(page + 1)}>; rel="next"`;
      return Promise.resolve(answer(200, pages[page - 1], page < pages.length ? next : null));
    }
    if (url === "https://api.github.com/graphql") {
      return Promise.resolve(answer(200, { errors: options.graphqlErrors }));
    }
    return Promise.resolve(answer(201, { html_url: PULL_URL }));
  };
  const propose = (requests: readonly PlayerRequest[] = [vita]) =>
    proposePlayers({
      requests,
      catalog: testCatalog(),
      playersFile: PLAYERS,
      repository: REPOSITORY,
      sha: SHA,
      run: "42-1",
      token: "github-token",
      fetcher,
    });
  return { calls, propose, writes: () => calls.filter(({ call }) => !call.startsWith("GET ")) };
}

const commitSchema = z.object({
  query: z.string(),
  variables: z.object({
    input: z.object({
      branch: z.object({ repositoryNameWithOwner: z.string(), branchName: z.string() }),
      expectedHeadOid: z.string(),
      message: z.object({ headline: z.string() }),
      fileChanges: z.object({
        additions: z.array(z.object({ path: z.string(), contents: z.string() })).length(1),
      }),
    }),
  }),
});
const pullSchema = z.object({
  title: z.string(),
  head: z.string(),
  base: z.string(),
  body: z.string(),
});

/** [count] requests, each in an app of its own. */
function manyRequests(count: number): PlayerRequest[] {
  return Array.from({ length: count }, (_unused, index) => ({
    ...vita,
    package: `org.example.app${String(index).padStart(2, "0")}`,
  }));
}

/** The packages the opened pull request's text asks for. */
function askedFor(github: ReturnType<typeof fakeGithub>): string[] {
  const { body } = pullSchema.parse(github.writes().at(-1)?.body);
  return [...body.matchAll(/<!-- package: (\S+) -->/g)].map(([, name]) => name ?? "");
}

describe("proposePlayers", () => {
  test("asks for 20 apps at most, the first in the list", async () => {
    const github = fakeGithub();
    const requests = manyRequests(25);
    await github.propose(requests);
    expect(askedFor(github)).toEqual(requests.slice(0, 20).map((request) => request.package));
  });

  test("gives no place to an app that an earlier pull request settled", async () => {
    const settled = manyRequests(25);
    const body = settled.map((request) => `<!-- package: ${request.package} -->`).join("\n");
    const github = fakeGithub({ pulls: [[pull({ body })]] });
    await github.propose([...settled, vita]);
    expect(askedFor(github)).toEqual([vita.package]);
  });

  test("opens a pull request with the drafts from the commit it was given", async () => {
    const github = fakeGithub();
    expect(await github.propose()).toEqual({ opened: PULL_URL });
    expect(github.writes().map(({ call }) => call)).toEqual([
      `POST ${REPO_API}/git/refs`,
      "POST https://api.github.com/graphql",
      `POST ${REPO_API}/pulls`,
    ]);
    expect(github.calls.every((call) => call.authorization === "Bearer github-token")).toBe(true);
    const [ref, commit, opened] = github.writes().map(({ body }) => body);
    expect(ref).toEqual({ ref: `refs/heads/${BRANCH}`, sha: SHA });
    const { input } = commitSchema.parse(commit).variables;
    expect(input.branch).toEqual({ repositoryNameWithOwner: REPOSITORY, branchName: BRANCH });
    expect(input.expectedHeadOid).toBe(SHA);
    expect(pullSchema.parse(opened)).toMatchObject({
      title: "feat(catalog): add requested players",
      head: BRANCH,
      base: "main",
    });
  });

  test("changes nothing in the players file but the entries it adds", async () => {
    const github = fakeGithub();
    await github.propose();
    const { additions } = commitSchema.parse(github.writes()[1]?.body).variables.input.fileChanges;
    expect(additions[0]?.path).toBe("catalog/players.json");
    const committed = Buffer.from(additions[0]?.contents ?? "", "base64").toString("utf8");
    const kept = PLAYERS.trimEnd().replace(/\n\]$/, "");
    expect(committed.startsWith(`${kept},\n  {\n    "id": "vita-next",\n`)).toBe(true);
    expect(committed.endsWith("  }\n]\n")).toBe(true);
    expect(committed).toContain('"consoles": ["switch"],');
  });

  test("describes each app in plain text, with a marker line for its package", async () => {
    const github = fakeGithub();
    await github.propose([vita, { ...vita, package: "org.example.two", versions: [] }]);
    const { body } = pullSchema.parse(github.writes()[2]?.body);
    expect(body).toContain(
      "| `Vita Next` | `org.example.vita.next` | Nintendo Switch | `0.9.2` | 2 | 3 |",
    );
    expect(body).toContain("| `org.example.two` | Nintendo Switch | none sent | 2 | 3 |");
    expect(body.match(/^<!-- package: .+ -->$/gm)).toEqual([
      "<!-- package: org.example.vita.next -->",
      "<!-- package: org.example.two -->",
    ]);
  });

  test("opens nothing without requests, or while one of its pull requests is open", async () => {
    const empty = fakeGithub();
    expect(await empty.propose([])).toEqual({ skipped: "no app was requested" });
    expect(empty.calls).toEqual([]);
    const busy = fakeGithub({ pulls: [[pull({ state: "open", body: null })]] });
    expect(await busy.propose()).toEqual({ skipped: "an earlier pull request is still open" });
    expect(busy.writes()).toEqual([]);
  });

  test("never asks again for a package an earlier pull request named", async () => {
    const settled = fakeGithub({ pulls: [[], [pull()]] });
    expect(await settled.propose()).toEqual({
      skipped: "earlier pull requests settled every requested app",
    });
    expect(settled.writes()).toEqual([]);
    const two = { ...vita, package: "org.example.two", name: "Two" };
    const half = fakeGithub({ pulls: [[pull()]] });
    await half.propose([vita, two]);
    const { body } = pullSchema.parse(half.writes()[2]?.body);
    expect(body).toContain("org.example.two");
    expect(body).not.toContain("org.example.vita.next");
  });

  test.each([
    ["a fork's", { from: "someone/muninn" }],
    ["a deleted fork's", { from: null }],
    ["another author's", { author: "someone" }],
    ["another branch's", { ref: "feat/players" }],
  ])("ignores %s pull request", async (_name, change) => {
    const github = fakeGithub({ pulls: [[pull(change), pull({ ...change, state: "open" })]] });
    expect(await github.propose()).toEqual({ opened: PULL_URL });
  });

  test("reads only whole marker lines", async () => {
    const body = "| `x <!-- package: org.example.vita.next -->` |";
    const github = fakeGithub({ pulls: [[pull({ body })]] });
    expect(await github.propose()).toEqual({ opened: PULL_URL });
  });

  test("takes its branch away when it can't finish", async () => {
    const remove = `DELETE ${REPO_API}/git/refs/heads/${BRANCH}`;
    const refused = fakeGithub({ fail: { [`POST ${REPO_API}/pulls`]: 403 } });
    await expect(refused.propose()).rejects.toThrow(
      /HTTP 403.*Allow GitHub Actions to create and approve pull requests/s,
    );
    expect(refused.calls.at(-1)?.call).toBe(remove);
    const uncommitted = fakeGithub({ graphqlErrors: [{ message: "stale head" }] });
    await expect(uncommitted.propose()).rejects.toThrow(/stale head/);
    expect(uncommitted.calls.at(-1)?.call).toBe(remove);
    const broken = fakeGithub({ fail: { [`POST ${REPO_API}/pulls`]: 500, [remove]: 500 } });
    await expect(broken.propose()).rejects.toThrow(/pulls failed: HTTP 500/);
  });

  test("keeps a pull request GitHub opened when the answer was lost", async () => {
    const github = fakeGithub({ answerLost: true });
    expect(await github.propose()).toEqual({ opened: PULL_URL });
    expect(github.calls.at(-1)?.call).toBe(ON_BRANCH);
    expect(github.writes().some(({ call }) => call.startsWith("DELETE "))).toBe(false);
  });

  test("keeps its branch when it can't tell whether a pull request was opened", async () => {
    const github = fakeGithub({ fail: { [`POST ${REPO_API}/pulls`]: 502, [ON_BRANCH]: 502 } });
    await expect(github.propose()).rejects.toThrow(/pulls failed: HTTP 502/);
    expect(github.writes().some(({ call }) => call.startsWith("DELETE "))).toBe(false);
  });

  test("fails when the pull requests can't be listed", async () => {
    const list = `GET ${REPO_API}/pulls?state=all&per_page=100`;
    const github = fakeGithub({ fail: { [list]: 502 } });
    await expect(github.propose()).rejects.toThrow(/HTTP 502/);
    expect(github.writes()).toEqual([]);
  });
});
