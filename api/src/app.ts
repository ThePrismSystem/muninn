import { SESSION_ID_PATTERN } from "@muninn/shared";

import { approveSession, hideDevice, hideSession, listHeld, showDevice } from "./admin.js";
import { networkHash, registerDevice } from "./devices.js";
import { exportHiddenDevices, exportSessions } from "./export.js";
import { countFailure } from "./failures.js";
import { apiError, STATUS } from "./http.js";
import { listFailures, listPending, rawSession, reportResult } from "./intake.js";
import { receiveSession, sessionStatus } from "./sessions.js";

export interface Env {
  readonly DB: D1Database;
  readonly SESSIONS: R2Bucket;
  /** Counts requests to the public routes per network. */
  readonly PUBLIC_LIMITER: RateLimit;
  /** The share of R2's free tier this environment may use, from 1 to 100. */
  readonly R2_BUDGET_PERCENT: string;
  readonly DEVICE_KEY_SECRET: string;
  readonly IP_HASH_SECRET: string;
  readonly EXPORT_TOKEN: string;
  readonly INTAKE_TOKEN: string;
  readonly ADMIN_TOKEN: string;
}

/** What every handler gets besides the request: the clock. */
export interface Context {
  readonly now: () => Date;
}

export type Handler = (
  request: Request,
  env: Env,
  context: Context,
  params: readonly string[],
) => Promise<Response>;

export interface Route {
  readonly method: string;
  /** Matched against the whole path; its groups become the handler's params. */
  readonly path: RegExp;
  readonly handler: Handler;
  /** Counted against the caller's network: the routes anyone can call without a token. */
  readonly limited?: boolean;
}

export interface App {
  fetch(request: Request, env: Env): Promise<Response>;
}

/** The rate limit's period, from wrangler.jsonc, which a refused caller waits out. */
const LIMIT_PERIOD_SECONDS = 60;

async function overLimit(request: Request, env: Env): Promise<boolean> {
  const key = await networkHash(request, env.IP_HASH_SECRET);
  const { success } = await env.PUBLIC_LIMITER.limit({ key });
  return !success;
}

function rateLimited(): Response {
  const response = apiError(
    "rate_limited",
    "This network has sent too many requests. Wait a minute and try again.",
    STATUS.tooMany,
  );
  response.headers.set("Retry-After", String(LIMIT_PERIOD_SECONDS));
  return response;
}

/**
 * The answer to anything that throws: JSON the app reads as busy, in place of Cloudflare's
 * HTML page, which it would read as no connection. The error is counted for the day with
 * nothing about the request, so the hourly check can report it.
 */
async function internalError(env: Env, now: Date): Promise<Response> {
  try {
    await countFailure(env.DB, "error", now);
  } catch {
    // D1 may be what failed; the caller still gets its answer.
  }
  return apiError(
    "internal",
    "Something went wrong on Muninn's side. Try again later.",
    STATUS.internal,
  );
}

export function createRouter(routes: readonly Route[], context: Context): App {
  return {
    async fetch(request, env) {
      try {
        return await route(routes, context, request, env);
      } catch {
        return internalError(env, context.now());
      }
    },
  };
}

async function route(
  routes: readonly Route[],
  context: Context,
  request: Request,
  env: Env,
): Promise<Response> {
  const { pathname } = new URL(request.url);
  const onPath = routes.flatMap((candidate) => {
    const match = candidate.path.exec(pathname);
    return match === null ? [] : [{ route: candidate, params: match.slice(1) }];
  });
  const found = onPath.find((entry) => entry.route.method === request.method);
  if (found !== undefined) {
    if (found.route.limited === true && (await overLimit(request, env))) {
      return rateLimited();
    }
    return found.route.handler(request, env, context, found.params);
  }
  if (onPath.length === 0) {
    return apiError("not_found", "There's nothing at this path.", STATUS.notFound);
  }
  const allowed = onPath.map((entry) => entry.route.method).join(", ");
  const response = apiError(
    "method_not_allowed",
    `This path takes ${allowed}.`,
    STATUS.methodNotAllowed,
  );
  response.headers.set("Allow", allowed);
  return response;
}

/** A session id, exactly as the shared schemas accept it. */
const UUID = SESSION_ID_PATTERN;
const SESSION_PATH = new RegExp(`^/v1/sessions/(${UUID})$`);

const ROUTES: readonly Route[] = [
  { method: "POST", path: /^\/v1\/devices$/, handler: registerDevice, limited: true },
  { method: "PUT", path: SESSION_PATH, handler: receiveSession, limited: true },
  { method: "GET", path: SESSION_PATH, handler: sessionStatus, limited: true },
  { method: "GET", path: /^\/v1\/export\/sessions$/, handler: exportSessions },
  { method: "GET", path: /^\/v1\/export\/hidden-devices$/, handler: exportHiddenDevices },
  { method: "GET", path: /^\/v1\/intake\/pending$/, handler: listPending },
  { method: "GET", path: /^\/v1\/intake\/failures$/, handler: listFailures },
  { method: "GET", path: new RegExp(`^/v1/intake/sessions/(${UUID})/raw$`), handler: rawSession },
  { method: "POST", path: new RegExp(`^/v1/intake/sessions/(${UUID})$`), handler: reportResult },
  { method: "GET", path: /^\/v1\/admin\/held$/, handler: listHeld },
  {
    method: "POST",
    path: new RegExp(`^/v1/admin/sessions/(${UUID})/approve$`),
    handler: approveSession,
  },
  { method: "POST", path: new RegExp(`^/v1/admin/sessions/(${UUID})/hide$`), handler: hideSession },
  { method: "POST", path: /^\/v1\/admin\/devices\/([0-9a-f]{16})\/hide$/, handler: hideDevice },
  { method: "POST", path: /^\/v1\/admin\/devices\/([0-9a-f]{16})\/show$/, handler: showDevice },
];

export function createApp(now: () => Date = () => new Date()): App {
  return createRouter(ROUTES, { now });
}
