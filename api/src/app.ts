import { approveSession, hideDevice, hideSession, listHeld, showDevice } from "./admin.js";
import { registerDevice } from "./devices.js";
import { exportHiddenDevices, exportSessions } from "./export.js";
import { apiError, STATUS } from "./http.js";
import { submitSession } from "./sessions.js";

import type { WorkerBundle } from "./bundle.js";

export interface Env {
  readonly DB: D1Database;
  readonly REGISTRATIONS: KVNamespace;
  readonly DEVICE_KEY_SECRET: string;
  readonly IP_HASH_SECRET: string;
  readonly EXPORT_TOKEN: string;
  readonly ADMIN_TOKEN: string;
}

/** What every handler gets besides the request: the bundled catalog and the clock. */
export interface Context {
  readonly bundle: WorkerBundle;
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
}

export interface App {
  fetch(request: Request, env: Env): Promise<Response>;
}

export function createRouter(routes: readonly Route[], context: Context): App {
  return {
    fetch(request, env) {
      const { pathname } = new URL(request.url);
      const onPath = routes.flatMap((route) => {
        const match = route.path.exec(pathname);
        return match === null ? [] : [{ route, params: match.slice(1) }];
      });
      const found = onPath.find(({ route }) => route.method === request.method);
      if (found !== undefined) {
        return found.route.handler(request, env, context, found.params);
      }
      if (onPath.length === 0) {
        return Promise.resolve(
          apiError("not_found", "There's nothing at this path.", STATUS.notFound),
        );
      }
      const allowed = onPath.map(({ route }) => route.method).join(", ");
      const response = apiError(
        "method_not_allowed",
        `This path takes ${allowed}.`,
        STATUS.methodNotAllowed,
      );
      response.headers.set("Allow", allowed);
      return Promise.resolve(response);
    },
  };
}

const ROUTES: readonly Route[] = [
  { method: "POST", path: /^\/v1\/devices$/, handler: registerDevice },
  { method: "POST", path: /^\/v1\/sessions$/, handler: submitSession },
  { method: "GET", path: /^\/v1\/export\/sessions$/, handler: exportSessions },
  { method: "GET", path: /^\/v1\/export\/hidden-devices$/, handler: exportHiddenDevices },
  { method: "GET", path: /^\/v1\/admin\/held$/, handler: listHeld },
  {
    method: "POST",
    path: /^\/v1\/admin\/sessions\/([0-9a-f-]{36})\/approve$/,
    handler: approveSession,
  },
  { method: "POST", path: /^\/v1\/admin\/sessions\/([0-9a-f-]{36})\/hide$/, handler: hideSession },
  { method: "POST", path: /^\/v1\/admin\/devices\/([0-9a-f]{16})\/hide$/, handler: hideDevice },
  { method: "POST", path: /^\/v1\/admin\/devices\/([0-9a-f]{16})\/show$/, handler: showDevice },
];

export function createApp(bundle: WorkerBundle, now: () => Date = () => new Date()): App {
  return createRouter(ROUTES, { bundle, now });
}
