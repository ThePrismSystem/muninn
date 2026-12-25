import { apiErrorSchema, sessionId } from "@muninn/shared";
import { env } from "cloudflare:workers";
import { beforeEach, describe, expect, test, vi } from "vitest";

import { API, newIp } from "../test/fixtures.js";

import { createApp, createRouter, type Route } from "./app.js";
import { json } from "./http.js";

import worker from "./index.js";

const echo: Route = {
  method: "POST",
  path: /^\/v1\/things\/([a-z]+)$/,
  handler: (_request, _env, context, params) =>
    Promise.resolve(json({ params, now: context.now().toISOString() })),
};

const NOW = new Date("2026-12-10T12:00:00Z");
const router = createRouter([echo], { now: () => NOW });

async function errorOf(response: Response) {
  return apiErrorSchema.parse(await response.json());
}

describe("createRouter", () => {
  test("hands a matching route its path parameters and the context", async () => {
    const response = await router.fetch(
      new Request("https://api.test/v1/things/abc", { method: "POST" }),
      env,
    );
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ params: ["abc"], now: NOW.toISOString() });
  });

  test("answers 404 for an unknown path", async () => {
    const response = await router.fetch(new Request("https://api.test/v1/nothing"), env);
    expect(response.status).toBe(404);
    expect((await errorOf(response)).error).toBe("not_found");
  });

  test("answers 405 for a known path with another method", async () => {
    const response = await router.fetch(new Request("https://api.test/v1/things/abc"), env);
    expect(response.status).toBe(405);
    expect((await errorOf(response)).error).toBe("method_not_allowed");
    expect(response.headers.get("Allow")).toBe("POST");
  });
});

const PER_MINUTE = 30;
const ok = () => Promise.resolve(json({}));
const limitedRouter = createRouter(
  [
    { method: "GET", path: /^\/v1\/limited$/, handler: ok, limited: true },
    { method: "GET", path: /^\/v1\/open$/, handler: ok },
  ],
  { now: () => NOW },
);

function from(app: { fetch: typeof router.fetch }, ip: string, path: string, token?: string) {
  const headers: Record<string, string> = { "CF-Connecting-IP": ip };
  if (token !== undefined) {
    headers.Authorization = `Bearer ${token}`;
  }
  return app.fetch(new Request(`${API}${path}`, { headers }), env);
}

/** The local limiter counts in windows aligned to the wall clock, like LIMIT_PERIOD_SECONDS. */
const WINDOW_MS = 60_000;
/** Far longer than a burst of 31 requests takes, even on a slow runner. */
const BURST_MARGIN_MS = 3_000;

/** How long to wait so a burst starting at now ends in the window it started in. */
function waitBeforeBurst(now: number): number {
  const left = WINDOW_MS - (now % WINDOW_MS);
  return left < BURST_MARGIN_MS ? left : 0;
}

/** A random /64, as a prefix to append an interface id to. */
function newBlock(): string {
  const groups = Array.from(crypto.getRandomValues(new Uint16Array(3)), (group) =>
    group.toString(16),
  );
  return `2001:db8:${groups.join(":")}`;
}

describe("a burst of limited requests", () => {
  test("waits for a fresh window when the current one is about to end", () => {
    expect(waitBeforeBurst(0)).toBe(0);
    expect(waitBeforeBurst(57_000)).toBe(0);
    expect(waitBeforeBurst(59_000)).toBe(1_000);
    expect(waitBeforeBurst(3 * 60_000 + 59_950)).toBe(50);
  });
});

describe("the rate limit", () => {
  beforeEach(async () => {
    await new Promise((resolve) => setTimeout(resolve, waitBeforeBurst(Date.now())));
  });

  test("answers 429 once a network passes 30 requests a minute on a limited route", async () => {
    const ip = newIp();
    for (let index = 0; index < PER_MINUTE; index += 1) {
      expect((await from(limitedRouter, ip, "/v1/limited")).status).toBe(200);
    }
    const over = await from(limitedRouter, ip, "/v1/limited");
    expect(over.status).toBe(429);
    expect((await errorOf(over)).error).toBe("rate_limited");
    expect(over.headers.get("Retry-After")).toBe("60");
    expect((await from(limitedRouter, newIp(), "/v1/limited")).status).toBe(200);
  });

  test("counts every address in an IPv6 /64 as one network", async () => {
    const block = newBlock();
    for (let index = 0; index < PER_MINUTE; index += 1) {
      expect((await from(limitedRouter, `${block}::1`, "/v1/limited")).status).toBe(200);
    }
    expect((await from(limitedRouter, `${block}::2`, "/v1/limited")).status).toBe(429);
  });

  test("never counts a route without a limit", async () => {
    const ip = newIp();
    for (let index = 0; index <= PER_MINUTE; index += 1) {
      expect((await from(limitedRouter, ip, "/v1/open")).status).toBe(200);
    }
  });

  test("limits the public routes and leaves the token routes alone", async () => {
    const app = createApp(() => NOW);
    const ip = newIp();
    const status = `/v1/sessions/${crypto.randomUUID()}`;
    for (let index = 0; index < PER_MINUTE; index += 1) {
      expect((await from(app, ip, status)).status).toBe(404);
    }
    expect((await from(app, ip, status)).status).toBe(429);
    for (let index = 0; index <= PER_MINUTE; index += 1) {
      expect((await from(app, ip, "/v1/intake/pending", env.INTAKE_TOKEN)).status).toBe(200);
    }
  });
});

describe("a handler that throws", () => {
  const broken: Route = {
    method: "GET",
    path: /^\/v1\/broken$/,
    handler: () => Promise.reject(new Error("D1 is down")),
  };
  const failing = (now: Date) => createRouter([broken], { now: () => now });

  async function errorsOn(day: string): Promise<number> {
    const row = await env.DB.prepare("SELECT count FROM failures WHERE kind = 'error' AND day = ?")
      .bind(day)
      .first<{ count: number }>();
    return row?.count ?? 0;
  }

  test("answers JSON 500 and counts the error for its day", async () => {
    const now = new Date("2031-03-04T05:06:07Z");
    for (const expected of [1, 2]) {
      const response = await failing(now).fetch(new Request(`${API}/v1/broken`), env);
      expect(response.status).toBe(500);
      expect((await errorOf(response)).error).toBe("internal");
      expect(await errorsOn("2031-03-04")).toBe(expected);
    }
  });

  test("still answers JSON 500 when the error can't be counted", async () => {
    vi.spyOn(env.DB, "batch").mockRejectedValueOnce(new Error("D1 is down"));
    const response = await failing(new Date("2031-03-05T00:00:00Z")).fetch(
      new Request(`${API}/v1/broken`),
      env,
    );
    expect(response.status).toBe(500);
    expect((await errorOf(response)).error).toBe("internal");
    expect(await errorsOn("2031-03-05")).toBe(0);
  });
});

describe("the session routes", () => {
  test("take only the session ids the shared schemas accept", async () => {
    const app = createApp(() => NOW);
    const put = (id: string) =>
      app.fetch(
        new Request(`${API}/v1/sessions/${id}`, {
          method: "PUT",
          headers: { "CF-Connecting-IP": newIp() },
        }),
        env,
      );
    const refused = [
      "00000000-0000-0000-0000-000000000001",
      "3f0c9a52-8d1e-0b7a-9c2f-6e5d4b3a2f10",
      "3f0c9a52-8d1e-4b7a-7c2f-6e5d4b3a2f10",
      "3F0C9A52-8D1E-4B7A-9C2F-6E5D4B3A2F10",
    ];
    for (const id of refused) {
      expect(sessionId.safeParse(id).success).toBe(false);
      expect((await errorOf(await put(id))).error).toBe("not_found");
    }
    const id = crypto.randomUUID();
    expect(sessionId.safeParse(id).success).toBe(true);
    expect((await errorOf(await put(id))).error).toBe("unknown_device");
  });
});

describe("the deployed Worker", () => {
  test("answers through the default export", async () => {
    const response = await worker.fetch(new Request("https://api.test/v1/nothing"), env);
    expect(response.status).toBe(404);
  });
});
