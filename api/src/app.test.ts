import { apiErrorSchema } from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";

import { testBundle } from "../test/fixtures.js";

import { createRouter, type Route } from "./app.js";
import { json } from "./http.js";

import worker from "./index.js";

const echo: Route = {
  method: "POST",
  path: /^\/v1\/things\/([a-z]+)$/,
  handler: (_request, _env, context, params) =>
    Promise.resolve(json({ params, minDevices: context.bundle.minDevices })),
};

const router = createRouter([echo], { bundle: testBundle, now: () => new Date() });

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
    expect(await response.json()).toEqual({ params: ["abc"], minDevices: 3 });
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

describe("the deployed Worker", () => {
  test("loads the real bundle and answers", async () => {
    const response = await worker.fetch(new Request("https://api.test/v1/nothing"), env);
    expect(response.status).toBe(404);
  });
});
