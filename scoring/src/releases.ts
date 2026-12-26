import { label } from "@muninn/shared";
import { z } from "zod";

import { githubHeaders, nextPage } from "./github.js";

import type { DriverSource, Release } from "@muninn/shared";

export interface HttpResponse {
  readonly ok: boolean;
  readonly status: number;
  readonly headers: { get(name: string): string | null };
  json(): Promise<unknown>;
  arrayBuffer(): Promise<ArrayBuffer>;
}

/** Pages of 100 releases to read before giving up: 5,000 releases. */
const MAX_PAGES = 50;

export type Fetcher = (
  url: string,
  init: { method?: string; headers: Record<string, string>; body?: string },
) => Promise<HttpResponse>;

/** The fields used from GitHub's list-releases response. */
const githubReleasesSchema = z.array(
  z.object({
    tag_name: z.string().min(1),
    name: z.string().nullable(),
    published_at: z.iso.datetime().nullable(),
    draft: z.boolean(),
    prerelease: z.boolean(),
    html_url: z.url(),
  }),
);

/** Told each release skipped because its tag isn't a label, which no session could name. */
export type SkippedRelease = (source: string, tag: string) => void;

async function listReleases(
  source: DriverSource,
  fetcher: Fetcher,
  token: string | undefined,
  skipped: SkippedRelease,
): Promise<Release[]> {
  const headers = githubHeaders(token);
  const failure = (reason: unknown): Error =>
    new Error(
      `Couldn't list the releases of ${source.repository}: ${reason instanceof Error ? reason.message : String(reason)}`,
    );
  const found: z.infer<typeof githubReleasesSchema> = [];
  let url: string | null =
    `https://api.github.com/repos/${source.repository}/releases?per_page=100`;
  for (let page = 0; url !== null; page += 1) {
    if (page === MAX_PAGES) {
      throw failure(`more than ${String(MAX_PAGES)} pages of releases`);
    }
    const response = await fetcher(url, { headers }).catch((error: unknown) => {
      throw failure(error);
    });
    if (!response.ok) {
      throw failure(`HTTP ${String(response.status)}`);
    }
    const body = await response.json().catch((error: unknown) => {
      throw failure(error);
    });
    const parsed = githubReleasesSchema.safeParse(body);
    if (!parsed.success) {
      throw new Error(`GitHub sent an unexpected release list for ${source.repository}`);
    }
    found.push(...parsed.data);
    url = nextPage(response.headers.get("Link"));
  }
  return found
    .flatMap((release) => {
      if (release.draft || release.published_at === null) {
        return [];
      }
      if (!label.safeParse(release.tag_name).success) {
        skipped(source.id, release.tag_name);
        return [];
      }
      return [
        {
          tag: release.tag_name,
          name: release.name ?? release.tag_name,
          publishedAt: release.published_at,
          prerelease: release.prerelease,
          url: release.html_url,
        },
      ];
    })
    .sort((left, right) => right.publishedAt.localeCompare(left.publishedAt));
}

/**
 * Lists each driver source's published releases on GitHub, newest first. Fails naming
 * the repository when one can't be listed, so a catalog never goes out with a source's
 * releases silently missing.
 */
export async function discoverReleases(
  sources: readonly DriverSource[],
  fetcher: Fetcher,
  token?: string,
  skipped: SkippedRelease = () => undefined,
): Promise<Record<string, Release[]>> {
  const releases: Record<string, Release[]> = {};
  for (const source of sources) {
    releases[source.id] = await listReleases(source, fetcher, token, skipped);
  }
  return releases;
}

/**
 * Each source's releases from GitHub, with every release an earlier catalog published that
 * GitHub no longer lists, newest first. A deleted release keeps the sessions that named it.
 * Only the sources in current are kept.
 */
export function keptReleases(
  current: Readonly<Record<string, readonly Release[]>>,
  published: Readonly<Record<string, readonly Release[]>>,
): Record<string, Release[]> {
  return Object.fromEntries(
    Object.entries(current).map(([source, releases]) => {
      const tags = new Set(releases.map((release) => release.tag));
      const gone = (Object.hasOwn(published, source) ? (published[source] ?? []) : []).filter(
        (release) => !tags.has(release.tag),
      );
      return [
        source,
        [...releases, ...gone].sort((left, right) =>
          right.publishedAt.localeCompare(left.publishedAt),
        ),
      ];
    }),
  );
}
