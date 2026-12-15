import { z } from "zod";

import { oncePerId } from "./games.js";

import type { Fetcher } from "./releases.js";

const TOKEN_URL = "https://id.twitch.tv/oauth2/token";
const GAMES_URL = "https://api.igdb.com/v4/games";
/** IGDB's largest page. */
const PAGE_SIZE = 500;
/** Main games, standalone expansions, remakes, remasters, expanded games and ports. */
const GAME_TYPES = "0,4,8,9,10,11";
const MS_PER_SECOND = 1000;
/** Demos and bundles that IGDB types as games. */
const NOT_A_GAME = /\b(?:demo(?: version| ver\.?)?|bundle)$/i;

export interface IgdbCredentials {
  readonly clientId: string;
  readonly clientSecret: string;
}

const tokenSchema = z.object({ access_token: z.string().min(1) });

/** Not strict: IGDB also returns an id on each game and release date. */
const gamesPageSchema = z.array(
  z.object({
    name: z.string(),
    release_dates: z
      .array(z.object({ platform: z.number().optional(), date: z.number().optional() }))
      .optional(),
  }),
);
type IgdbGame = z.infer<typeof gamesPageSchema>[number];

async function signIn(fetcher: Fetcher, credentials: IgdbCredentials): Promise<string> {
  const body = new URLSearchParams({
    client_id: credentials.clientId,
    client_secret: credentials.clientSecret,
    grant_type: "client_credentials",
  });
  const response = await fetcher(TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: body.toString(),
  });
  if (!response.ok) {
    throw new Error(`IGDB sign-in failed: HTTP ${String(response.status)}`);
  }
  return tokenSchema.parse(await response.json()).access_token;
}

function releasedOn(game: IgdbGame, platform: number, releasedBy: Date): boolean {
  return (game.release_dates ?? []).some(
    (release) =>
      release.platform === platform &&
      release.date !== undefined &&
      release.date * MS_PER_SECOND <= releasedBy.getTime(),
  );
}

/**
 * The titles IGDB lists for one platform, keeping only games with a dated release on
 * that platform on or before releasedBy, one per game id.
 */
export async function igdbTitles(
  fetcher: Fetcher,
  credentials: IgdbCredentials,
  platform: number,
  releasedBy: Date,
): Promise<string[]> {
  const token = await signIn(fetcher, credentials);
  const titles: string[] = [];
  for (let offset = 0; ; offset += PAGE_SIZE) {
    const response = await fetcher(GAMES_URL, {
      method: "POST",
      headers: { "Client-ID": credentials.clientId, Authorization: `Bearer ${token}` },
      body: `fields name,release_dates.platform,release_dates.date; where platforms = (${String(platform)}) & game_type = (${GAME_TYPES}); sort id asc; limit ${String(PAGE_SIZE)}; offset ${String(offset)};`,
    });
    if (!response.ok) {
      throw new Error(`IGDB answered HTTP ${String(response.status)}`);
    }
    const page = gamesPageSchema.parse(await response.json());
    for (const game of page.filter((entry) => releasedOn(entry, platform, releasedBy))) {
      const name = game.name.trim();
      if (name !== "" && !NOT_A_GAME.test(name)) {
        titles.push(name);
      }
    }
    if (page.length < PAGE_SIZE) {
      return oncePerId(titles);
    }
  }
}
