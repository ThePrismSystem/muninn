import { playerSchema, type Catalog } from "@muninn/shared";
import { format } from "prettier";
import { z } from "zod";

import { githubHeaders, nextPage } from "./github.js";
import { withDrafts, type PlayerRequest } from "./requests.js";

import type { Fetcher, HttpResponse } from "./releases.js";

const API = "https://api.github.com";
const PLAYERS_PATH = "catalog/players.json";
const BASE_BRANCH = "main";
const BRANCH_PREFIX = "bot/players-";
/** Who opens a pull request made with a workflow's own token. */
const WORKFLOW_AUTHOR = "github-actions[bot]";
const TITLE = "feat(catalog): add requested players";
/** Apps in one pull request. The rest wait for the next one. */
const MAX_APPS = 20;
/** Pages of 100 pull requests to read before giving up. */
const MAX_PAGES = 50;
/** The repository's Prettier width, so the file keeps its format. */
const PRINT_WIDTH = 100;
const FORBIDDEN = 403;

interface Proposal {
  readonly requests: readonly PlayerRequest[];
  readonly catalog: Catalog;
  /** The text of catalog/players.json. */
  readonly playersFile: string;
  /** "owner/name". */
  readonly repository: string;
  /** The commit the drafts are added to. */
  readonly sha: string;
  /** "<run id>-<attempt>", which names the branch. */
  readonly run: string;
  readonly token: string;
  readonly fetcher: Fetcher;
}

const pullsSchema = z.array(
  z.object({
    state: z.string(),
    body: z.string().nullable(),
    user: z.object({ login: z.string() }).nullable(),
    head: z.object({
      ref: z.string(),
      repo: z.object({ full_name: z.string() }).nullable(),
    }),
  }),
);
type Pull = z.infer<typeof pullsSchema>[number];

async function send(
  { token, fetcher }: Proposal,
  method: string,
  url: string,
  body?: unknown,
): Promise<HttpResponse> {
  const response = await fetcher(url, {
    method,
    headers: { ...githubHeaders(token), "Content-Type": "application/json" },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  if (!response.ok) {
    const hint =
      response.status === FORBIDDEN
        ? '. Turn on "Allow GitHub Actions to create and approve pull requests" in the repository\'s Actions settings.'
        : "";
    throw new Error(`${method} ${url} failed: HTTP ${String(response.status)}${hint}`);
  }
  return response;
}

/** Every pull request this job has opened, whatever became of it. */
async function earlierPulls(proposal: Proposal): Promise<Pull[]> {
  const found: Pull[] = [];
  let url: string | null = `${API}/repos/${proposal.repository}/pulls?state=all&per_page=100`;
  for (let page = 0; url !== null; page += 1) {
    if (page === MAX_PAGES) {
      throw new Error(`more than ${String(MAX_PAGES)} pages of pull requests`);
    }
    const response = await send(proposal, "GET", url);
    found.push(...pullsSchema.parse(await response.json()));
    url = nextPage(response.headers.get("Link"));
  }
  return found.filter(
    (pull) =>
      pull.head.repo?.full_name === proposal.repository &&
      pull.head.ref.startsWith(BRANCH_PREFIX) &&
      pull.user?.login === WORKFLOW_AUTHOR,
  );
}

function marker(packageName: string): string {
  return `<!-- package: ${packageName} -->`;
}

/** The packages a pull request's text names on marker lines of their own. */
function markedPackages(body: string | null): string[] {
  return [...(body ?? "").matchAll(/^<!-- package: (\S+) -->\r?$/gm)].flatMap(
    ([, packageName]) => packageName ?? [],
  );
}

function appRow(request: PlayerRequest, catalog: Catalog): string {
  const consoles = catalog.consoles
    .filter((entry) => request.consoles.includes(entry.id))
    .map((entry) => entry.name);
  const versions = request.versions.map((version) => `\`${version}\``);
  return [
    "",
    `\`${request.name}\``,
    `\`${request.package}\``,
    consoles.join(", "),
    versions.length === 0 ? "none sent" : versions.join(", "),
    String(request.devices),
    String(request.sessions),
    "",
  ]
    .join(" | ")
    .trim();
}

function description(requests: readonly PlayerRequest[], catalog: Catalog): string {
  return `## What

Adds a draft entry for each app below. Owners recorded sessions in them, and Muninn found the library that loads custom drivers in each one.

| App | Package | Consoles | Versions | Thors | Sessions |
| --- | --- | --- | --- | --- | --- |
${requests.map((request) => appRow(request, catalog)).join("\n")}

${requests.map((request) => marker(request.package)).join("\n")}

## Before merging

1. Check that each app is a player, and take out the entry of any that isn't.
2. In \`${PLAYERS_PATH}\`, replace each \`TODO\` with the app's own steps for picking a driver, say in \`writtenFor\` which version they're for, and correct its id, name, kind, consoles and renderers.
3. Add the new ids to the list in \`shared/src/catalog/load.test.ts\`.

The checks fail until the steps are written. They run once you push to this branch or approve them here.

The sessions stay held until their app is in the catalog. The next hourly check then gives them their player. Muninn won't ask for an app in this table again, whether this is merged or closed.
`;
}

/** The players file as the repository's Prettier writes it. */
async function playersFileText(players: readonly unknown[]): Promise<string> {
  return format(JSON.stringify(players, null, 2), { parser: "json", printWidth: PRINT_WIDTH });
}

const committedSchema = z.object({
  errors: z.array(z.object({ message: z.string() })).nullish(),
});

/** Commits the drafts through GitHub, which signs the commit, as the repository requires. */
async function commitDrafts(
  proposal: Proposal,
  branch: string,
  requests: readonly PlayerRequest[],
): Promise<void> {
  const players = z.array(playerSchema).parse(JSON.parse(proposal.playersFile));
  const contents = await playersFileText(withDrafts(players, requests));
  const response = await send(proposal, "POST", `${API}/graphql`, {
    query:
      "mutation ($input: CreateCommitOnBranchInput!) { createCommitOnBranch(input: $input) { commit { oid } } }",
    variables: {
      input: {
        branch: { repositoryNameWithOwner: proposal.repository, branchName: branch },
        expectedHeadOid: proposal.sha,
        message: { headline: TITLE },
        fileChanges: {
          additions: [
            { path: PLAYERS_PATH, contents: Buffer.from(contents, "utf8").toString("base64") },
          ],
        },
      },
    },
  });
  const { errors } = committedSchema.parse(await response.json());
  if (errors && errors.length > 0) {
    throw new Error(
      `GitHub refused the commit: ${errors.map((error) => error.message).join("; ")}`,
    );
  }
}

const openedSchema = z.object({ html_url: z.url() });

/** The pull request GitHub opened on the job's branch, or null when it opened none. */
async function pullOn(proposal: Proposal, branch: string): Promise<string | null> {
  const owner = proposal.repository.slice(0, proposal.repository.indexOf("/"));
  const head = encodeURIComponent(`${owner}:${branch}`);
  const url = `${API}/repos/${proposal.repository}/pulls?head=${head}&state=all`;
  const [found] = z.array(openedSchema).parse(await (await send(proposal, "GET", url)).json());
  return found?.html_url ?? null;
}

/**
 * Opens one pull request with a draft catalog entry for each requested app that no earlier
 * pull request of its own named. Opens nothing while one is still open.
 */
export async function proposePlayers(
  proposal: Proposal,
): Promise<{ readonly opened: string } | { readonly skipped: string }> {
  if (proposal.requests.length === 0) {
    return { skipped: "no app was requested" };
  }
  const earlier = await earlierPulls(proposal);
  if (earlier.some((pull) => pull.state === "open")) {
    return { skipped: "an earlier pull request is still open" };
  }
  const settled = new Set(earlier.flatMap((pull) => markedPackages(pull.body)));
  const requests = proposal.requests
    .filter((request) => !settled.has(request.package))
    .slice(0, MAX_APPS);
  if (requests.length === 0) {
    return { skipped: "earlier pull requests settled every requested app" };
  }
  const branch = `${BRANCH_PREFIX}${proposal.run}`;
  const repo = `${API}/repos/${proposal.repository}`;
  await send(proposal, "POST", `${repo}/git/refs`, {
    ref: `refs/heads/${branch}`,
    sha: proposal.sha,
  });
  try {
    await commitDrafts(proposal, branch, requests);
    const response = await send(proposal, "POST", `${repo}/pulls`, {
      title: TITLE,
      head: branch,
      base: BASE_BRANCH,
      body: description(requests, proposal.catalog),
    });
    return { opened: openedSchema.parse(await response.json()).html_url };
  } catch (error) {
    // GitHub may have opened the pull request and lost only its answer. Deleting the branch
    // would close it, and a closed one settles its apps before anyone reviews them, so the branch goes only
    // once GitHub says it has no pull request.
    const opened = await pullOn(proposal, branch).catch(() => undefined);
    if (typeof opened === "string") {
      return { opened };
    }
    if (opened === null) {
      // The first failure is the one to report, so a failed clean-up leaves it in place.
      await send(proposal, "DELETE", `${repo}/git/refs/heads/${branch}`).catch(() => undefined);
    }
    throw error;
  }
}
