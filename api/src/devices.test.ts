import { MAX_BODY_BYTES, apiErrorSchema, registeredSchema } from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";

import {
  API,
  newAndroidId,
  newIp,
  newKeyPair,
  registrationBody,
  signedPost,
  testBundle,
  type TestKeyPair,
} from "../test/fixtures.js";

import { createApp } from "./app.js";
import { deviceKeyFor, ipHash, pseudonymFor } from "./crypto.js";

const NOW = new Date("2026-12-10T12:00:00Z");
const app = createApp(testBundle, () => NOW);
const DAY_SECONDS = 86_400;

async function register(keys: TestKeyPair, androidId: string, ip = newIp(), signedAt = NOW) {
  const request = await signedPost(
    "/v1/devices",
    registrationBody(keys, androidId, signedAt),
    keys,
    {
      "CF-Connecting-IP": ip,
    },
  );
  return app.fetch(request, env);
}

async function errorCode(response: Response) {
  return apiErrorSchema.parse(await response.json()).error;
}

describe("POST /v1/devices", () => {
  test("registers a new device under the keyed hash of its Android ID, and stores no ID", async () => {
    const keys = await newKeyPair();
    const androidId = newAndroidId();
    const response = await register(keys, androidId);
    expect(response.status).toBe(201);
    const { deviceKey } = registeredSchema.parse(await response.json());
    expect(deviceKey).toBe(await deviceKeyFor(androidId, env.DEVICE_KEY_SECRET));
    const row = await env.DB.prepare("SELECT * FROM devices WHERE device_key = ?")
      .bind(deviceKey)
      .first();
    expect(row).toMatchObject({
      pseudonym: await pseudonymFor(deviceKey),
      public_key: keys.publicKey,
      hidden: 0,
      registered_at: NOW.toISOString(),
      rekeyed_at: null,
    });
    for (const table of ["devices", "sessions", "pair_ratios"]) {
      const { results } = await env.DB.prepare(`SELECT * FROM ${table}`).all();
      expect(JSON.stringify(results)).not.toContain(androidId);
    }
  });

  test("takes a new key for a known Android ID, as after a reinstall", async () => {
    const androidId = newAndroidId();
    const first = registeredSchema.parse(
      await (await register(await newKeyPair(), androidId)).json(),
    );
    const keys = await newKeyPair();
    const response = await register(keys, androidId);
    expect(response.status).toBe(200);
    expect(registeredSchema.parse(await response.json()).deviceKey).toBe(first.deviceKey);
    const row = await env.DB.prepare(
      "SELECT public_key, rekeyed_at FROM devices WHERE device_key = ?",
    )
      .bind(first.deviceKey)
      .first();
    expect(row).toEqual({ public_key: keys.publicKey, rekeyed_at: NOW.toISOString() });
  });

  test("refuses an unsigned or wrongly signed registration", async () => {
    const keys = await newKeyPair();
    const body = registrationBody(keys, newAndroidId(), NOW);
    const unsigned = new Request(`${API}/v1/devices`, { method: "POST", body });
    expect(await errorCode(await app.fetch(unsigned, env))).toBe("bad_signature");
    const wrong = await signedPost("/v1/devices", body, await newKeyPair());
    const response = await app.fetch(wrong, env);
    expect(response.status).toBe(401);
    expect(await errorCode(response)).toBe("bad_signature");
  });

  test("tells malformed JSON apart from a malformed registration", async () => {
    const keys = await newKeyPair();
    const notJson = await app.fetch(await signedPost("/v1/devices", "{", keys), env);
    expect(notJson.status).toBe(400);
    expect(await errorCode(notJson)).toBe("invalid_json");
    const body = JSON.stringify({
      androidId: "XYZ",
      publicKey: keys.publicKey,
      signedAt: NOW.toISOString(),
    });
    const invalid = await app.fetch(await signedPost("/v1/devices", body, keys), env);
    expect(invalid.status).toBe(400);
    const error = apiErrorSchema.parse(await invalid.json());
    expect(error.error).toBe("invalid_body");
    expect(error.issues?.map((issue) => issue.path)).toEqual(["androidId"]);
  });

  test("refuses a signature from a clock more than 10 minutes off, and says so", async () => {
    const elevenMinutes = 11 * 60 * 1000;
    const response = await register(
      await newKeyPair(),
      newAndroidId(),
      newIp(),
      new Date(NOW.getTime() - elevenMinutes),
    );
    expect(response.status).toBe(401);
    const error = apiErrorSchema.parse(await response.json());
    expect(error.error).toBe("stale_signature");
    expect(error.message).toContain("clock");
    const nineMinutes = 9 * 60 * 1000;
    expect(
      (
        await register(
          await newKeyPair(),
          newAndroidId(),
          newIp(),
          new Date(NOW.getTime() + nineMinutes),
        )
      ).status,
    ).toBe(201);
  });

  test("refuses a body over the size limit", async () => {
    const keys = await newKeyPair();
    const response = await app.fetch(
      await signedPost("/v1/devices", "x".repeat(MAX_BODY_BYTES + 1), keys),
      env,
    );
    expect(response.status).toBe(413);
    expect(await errorCode(response)).toBe("too_large");
  });

  test("allows 3 new devices per IP address a day, while re-keys and other addresses go on", async () => {
    const ip = newIp();
    const androidIds = [newAndroidId(), newAndroidId(), newAndroidId()];
    for (const androidId of androidIds) {
      expect((await register(await newKeyPair(), androidId, ip)).status).toBe(201);
    }
    const fourth = await register(await newKeyPair(), newAndroidId(), ip);
    expect(fourth.status).toBe(429);
    expect(await errorCode(fourth)).toBe("registration_limit");
    expect((await register(await newKeyPair(), androidIds[0] ?? "", ip)).status).toBe(200);
    expect((await register(await newKeyPair(), newAndroidId(), newIp())).status).toBe(201);
  });

  test("counts IPv6 addresses by their /64", async () => {
    const prefix = `2001:db8:${newAndroidId().slice(0, 4)}:7`;
    for (const host of ["::1", "::2", ":ab::3"]) {
      expect((await register(await newKeyPair(), newAndroidId(), `${prefix}${host}`)).status).toBe(
        201,
      );
    }
    expect(
      (await register(await newKeyPair(), newAndroidId(), `${prefix}:ffff:0:0:9`)).status,
    ).toBe(429);
    expect(
      (await register(await newKeyPair(), newAndroidId(), `${prefix.slice(0, -1)}8::1`)).status,
    ).toBe(201);
  });

  test("keeps each count under the keyed IP hash for 24 hours only", async () => {
    const ip = newIp();
    await register(await newKeyPair(), newAndroidId(), ip);
    const hash = await ipHash(ip, env.IP_HASH_SECRET);
    const { keys } = await env.REGISTRATIONS.list({ prefix: `${hash}:` });
    expect(keys).toHaveLength(1);
    const [entry] = keys;
    expect(entry?.name).not.toContain(ip);
    expect(entry?.expiration).toBeGreaterThan(Date.now() / 1000 + DAY_SECONDS - 60);
    expect(entry?.expiration).toBeLessThanOrEqual(Date.now() / 1000 + DAY_SECONDS + 1);
    expect(await env.REGISTRATIONS.get(entry?.name ?? "")).toBe("");
  });

  test("answers 405 to other methods", async () => {
    const response = await app.fetch(new Request(`${API}/v1/devices`), env);
    expect(response.status).toBe(405);
  });
});
