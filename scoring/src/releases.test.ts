import { describe, expect, test } from "vitest";

import { discoverReleases, type Fetcher, type HttpResponse } from "./releases.js";

import type { DriverSource } from "@muninn/shared";

const purple: DriverSource = {
  id: "purple-turnip",
  name: "Mr. Purple Turnip",
  repository: "MrPurple666/purple-turnip",
  gpuFamilies: ["adreno-7xx"],
};
const k11: DriverSource = {
  id: "k11mch1",
  name: "K11MCH1",
  repository: "K11MCH1/AdrenoToolsDrivers",
  gpuFamilies: ["adreno-7xx"],
};

function release(tag: string, publishedAt: string | null, changes: Record<string, unknown> = {}) {
  return {
    tag_name: tag,
    name: `Release ${tag}`,
    published_at: publishedAt,
    draft: false,
    prerelease: false,
    html_url: `https://github.com/example/releases/tag/${tag}`,
    ...changes,
  };
}

function respond(status: number, body: unknown, link: string | null = null): HttpResponse {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers(link === null ? {} : { Link: link }),
    json: () => Promise.resolve(body),
    arrayBuffer: () => Promise.resolve(new ArrayBuffer(0)),
  };
}

interface Call {
  readonly url: string;
  readonly headers: Record<string, string>;
}

function fakeFetcher(bodies: Record<string, HttpResponse>): { fetcher: Fetcher; calls: Call[] } {
  const calls: Call[] = [];
  const fetcher: Fetcher = (url, init) => {
    calls.push({ url, headers: init.headers });
    const repository = /repos\/(.+)\/releases/.exec(url)?.[1] ?? "";
    return Promise.resolve(bodies[repository] ?? respond(404, { message: "Not Found" }));
  };
  return { fetcher, calls };
}

describe("discoverReleases", () => {
  test("follows GitHub's next links past the first 100 releases", async () => {
    const page2 = "https://api.github.com/repositories/1/releases?per_page=100&page=2";
    const page3 = "https://api.github.com/repositories/1/releases?per_page=100&page=3";
    const pages: Record<string, HttpResponse> = {
      "https://api.github.com/repos/MrPurple666/purple-turnip/releases?per_page=100": respond(
        200,
        [release("v3", "2026-11-03T00:00:00Z")],
        `<${page2}>; rel="next", <${page3}>; rel="last"`,
      ),
      [page2]: respond(200, [release("v2", "2026-11-02T00:00:00Z")], `<${page3}>; rel="next"`),
      [page3]: respond(200, [release("v1", "2026-11-01T00:00:00Z")], `<${page2}>; rel="prev"`),
    };
    const calls: string[] = [];
    const fetcher: Fetcher = (url) => {
      calls.push(url);
      return Promise.resolve(pages[url] ?? respond(404, {}));
    };
    const releases = await discoverReleases([purple], fetcher);
    expect(releases["purple-turnip"]?.map((found) => found.tag)).toEqual(["v3", "v2", "v1"]);
    expect(calls).toHaveLength(3);
  });

  test("stops at a page limit rather than following links forever", async () => {
    const loop = "https://api.github.com/repos/MrPurple666/purple-turnip/releases?per_page=100";
    const fetcher: Fetcher = () => Promise.resolve(respond(200, [], `<${loop}>; rel="next"`));
    await expect(discoverReleases([purple], fetcher)).rejects.toThrow(
      /MrPurple666\/purple-turnip.*pages/,
    );
  });

  test("lists each source's published releases, newest first", async () => {
    const { fetcher, calls } = fakeFetcher({
      "MrPurple666/purple-turnip": respond(200, [
        release("v1", "2026-10-01T00:00:00Z"),
        release("v2", "2026-11-01T00:00:00Z", { name: null, prerelease: true }),
        release("v3", "2026-11-05T00:00:00Z", { draft: true }),
        release("v4", null),
      ]),
      "K11MCH1/AdrenoToolsDrivers": respond(200, [release("k1", "2026-09-01T00:00:00Z")]),
    });
    const releases = await discoverReleases([purple, k11], fetcher);
    expect(releases["purple-turnip"]).toEqual([
      {
        tag: "v2",
        name: "v2",
        publishedAt: "2026-11-01T00:00:00Z",
        prerelease: true,
        url: "https://github.com/example/releases/tag/v2",
      },
      {
        tag: "v1",
        name: "Release v1",
        publishedAt: "2026-10-01T00:00:00Z",
        prerelease: false,
        url: "https://github.com/example/releases/tag/v1",
      },
    ]);
    expect(releases.k11mch1?.map((entry) => entry.tag)).toEqual(["k1"]);
    expect(calls[0]?.url).toBe(
      "https://api.github.com/repos/MrPurple666/purple-turnip/releases?per_page=100",
    );
    expect(calls[0]?.headers).toMatchObject({
      Accept: "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "muninn-scoring",
    });
    expect(calls[0]?.headers.Authorization).toBeUndefined();
  });

  test("sends the token when given", async () => {
    const { fetcher, calls } = fakeFetcher({ "MrPurple666/purple-turnip": respond(200, []) });
    await discoverReleases([purple], fetcher, "secret-token");
    expect(calls[0]?.headers.Authorization).toBe("Bearer secret-token");
  });

  test("missingRepositoryNamesIt", async () => {
    const { fetcher } = fakeFetcher({ "MrPurple666/purple-turnip": respond(200, []) });
    await expect(discoverReleases([purple, k11], fetcher)).rejects.toThrow(
      /K11MCH1\/AdrenoToolsDrivers.*404/,
    );
  });

  test("a rate limit stops it the same way", async () => {
    const { fetcher } = fakeFetcher({
      "K11MCH1/AdrenoToolsDrivers": respond(403, { message: "rate limit" }),
    });
    await expect(discoverReleases([k11], fetcher)).rejects.toThrow(
      /K11MCH1\/AdrenoToolsDrivers.*403/,
    );
  });

  test("a network failure names the repository", async () => {
    const offline: Fetcher = () => Promise.reject(new Error("fetch failed"));
    await expect(discoverReleases([k11], offline)).rejects.toThrow(
      /K11MCH1\/AdrenoToolsDrivers.*fetch failed/,
    );
  });

  test("a body that isn't JSON names the repository", async () => {
    const garbled: Fetcher = () =>
      Promise.resolve({
        ok: true,
        status: 200,
        headers: new Headers(),
        json: () => Promise.reject(new SyntaxError("bad JSON")),
        arrayBuffer: () => Promise.resolve(new ArrayBuffer(0)),
      });
    await expect(discoverReleases([k11], garbled)).rejects.toThrow(
      /K11MCH1\/AdrenoToolsDrivers.*bad JSON/,
    );
  });

  test("an unexpected body names the repository", async () => {
    const { fetcher } = fakeFetcher({
      "K11MCH1/AdrenoToolsDrivers": respond(200, { message: "moved" }),
    });
    await expect(discoverReleases([k11], fetcher)).rejects.toThrow(/K11MCH1\/AdrenoToolsDrivers/);
  });
});
