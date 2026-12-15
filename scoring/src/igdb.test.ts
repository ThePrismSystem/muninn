import { describe, expect, test } from "vitest";

import { igdbTitles } from "./igdb.js";

import type { Fetcher, HttpResponse } from "./releases.js";

const TOKEN_URL = "https://id.twitch.tv/oauth2/token";
const GAMES_URL = "https://api.igdb.com/v4/games";
const SECRET = "fake-client-secret";
const CREDENTIALS = { clientId: "id", clientSecret: SECRET };
const SWITCH_2 = 508;
const RELEASED_BY = new Date("2026-12-14T00:00:00Z");
const PAGE = 500;

interface Call {
  readonly method: string | undefined;
  readonly url: string;
  readonly headers: Record<string, string>;
  readonly body: string | undefined;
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

/** Answers the sign-in, then each games request with the next page. */
function fakeIgdb(
  pages: unknown[][],
  status: { token?: number; games?: number } = {},
): { fetcher: Fetcher; calls: Call[] } {
  const calls: Call[] = [];
  const queue = [...pages];
  const fetcher: Fetcher = (url, init) => {
    calls.push({ method: init.method, url, headers: init.headers, body: init.body });
    if (url === TOKEN_URL) {
      return respond({ access_token: "token" }, status.token);
    }
    return respond(queue.shift() ?? [], status.games);
  };
  return { fetcher, calls };
}

function released(id: number, name: string): unknown {
  return { id, name, release_dates: [{ id: id * 10, platform: SWITCH_2, date: 1785801600 }] };
}

describe("igdbTitles", () => {
  test("keeps games with a dated release on the platform by the given day", async () => {
    const page = [
      released(1, "Kept"),
      { id: 2, name: "Other platform", release_dates: [{ id: 20, platform: 6, date: 1320364800 }] },
      { id: 3, name: "Later", release_dates: [{ id: 30, platform: SWITCH_2, date: 1893456000 }] },
      { id: 4, name: "Undated", release_dates: [{ id: 40, platform: SWITCH_2 }] },
      { id: 5, name: "No dates" },
    ];
    const { fetcher } = fakeIgdb([page]);
    expect(await igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY)).toEqual(["Kept"]);
  });

  test("signs in, then asks for the platform's games", async () => {
    const { fetcher, calls } = fakeIgdb([[released(1, "Kept")]]);
    await igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY);
    expect(calls[0]).toEqual({
      method: "POST",
      url: TOKEN_URL,
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: `client_id=id&client_secret=${SECRET}&grant_type=client_credentials`,
    });
    expect(calls[1]).toEqual({
      method: "POST",
      url: GAMES_URL,
      headers: { "Client-ID": "id", Authorization: "Bearer token" },
      body: "fields name,release_dates.platform,release_dates.date; where platforms = (508) & game_type = (0,4,8,9,10,11); sort id asc; limit 500; offset 0;",
    });
  });

  test("reads every page", async () => {
    const full = Array.from({ length: PAGE }, (_, index) =>
      released(index + 1, `Game ${String(index)}`),
    );
    const { fetcher, calls } = fakeIgdb([full, [released(PAGE + 1, "Last")]]);
    const titles = await igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY);
    expect(titles).toHaveLength(PAGE + 1);
    expect(calls).toHaveLength(3);
    expect(calls[2]?.body).toMatch(/offset 500;$/);
  });

  test("trims titles, keeps one per id and leaves out empty names", async () => {
    const { fetcher } = fakeIgdb([
      [released(1, " Alpha "), released(2, "ALPHA"), released(3, "  ")],
    ]);
    expect(await igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY)).toEqual(["Alpha"]);
  });

  test("leaves out demos and bundles that IGDB lists as games", async () => {
    const { fetcher } = fakeIgdb([
      [
        released(1, "Killing Harmony Demo Ver."),
        released(2, "Arcade Apocalypse Bundle"),
        released(3, "Puzzle Demo"),
        released(4, "Demolition Crew"),
      ],
    ]);
    expect(await igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY)).toEqual([
      "Demolition Crew",
    ]);
  });

  test("names the status when the sign-in fails, without the secret", async () => {
    const { fetcher } = fakeIgdb([], { token: 400 });
    const failure = igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY);
    await expect(failure).rejects.toThrow("IGDB sign-in failed: HTTP 400");
    await expect(failure).rejects.not.toThrow(SECRET);
  });

  test("names the status when IGDB refuses", async () => {
    const { fetcher } = fakeIgdb([], { games: 429 });
    await expect(igdbTitles(fetcher, CREDENTIALS, SWITCH_2, RELEASED_BY)).rejects.toThrow(
      "IGDB answered HTTP 429",
    );
  });
});
