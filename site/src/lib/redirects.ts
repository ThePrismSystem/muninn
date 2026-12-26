import { comparedConsoles } from "./compare.js";
import { DEFAULT_GPU_GROUP, paths } from "./names.js";

import type { SiteData } from "./data.js";

const MOVED = 301;

/**
 * Cloudflare's _redirects file: addresses a reader can reach by trimming a page's address that
 * have no page of their own. The default group lives at "/", and a console's address goes to
 * its games. Each is listed with and without its trailing slash.
 */
export function redirectsFile(data: SiteData): string {
  const moves = [
    { from: `/${DEFAULT_GPU_GROUP}/`, to: paths.home(DEFAULT_GPU_GROUP) },
    ...comparedConsoles(data).map(({ group, console }) => ({
      from: `/${group}/${console}/`,
      to: paths.games(group, console),
    })),
  ];
  return moves
    .flatMap(({ from, to }) =>
      [from.slice(0, -1), from].map((path) => `${path} ${to} ${String(MOVED)}\n`),
    )
    .join("");
}
