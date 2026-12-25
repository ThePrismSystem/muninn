import { MAX_REGISTRATION_BYTES, apiErrorSchema, registeredSchema } from "@muninn/shared";
import { env } from "cloudflare:workers";
import { describe, expect, test } from "vitest";

import {
  API,
  newAndroidId,
  newBlock,
  newIp,
  newKeyPair,
  registrationBody,
  signedPost,
  type TestKeyPair,
} from "../test/fixtures.js";

import { createApp } from "./app.js";
import { deviceKeyFor, pseudonymFor } from "./crypto.js";
import { networkHash } from "./devices.js";

const NOW = new Date("2026-12-10T12:00:00Z");
const app = createApp(() => NOW);
const DAY_MS = 86_400_000;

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
    for (const table of ["devices", "sessions", "r2_budget"]) {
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

  test("refuses a signature from a clock 11 minutes ahead", async () => {
    const elevenMinutes = 11 * 60 * 1000;
    const response = await register(
      await newKeyPair(),
      newAndroidId(),
      newIp(),
      new Date(NOW.getTime() + elevenMinutes),
    );
    expect(response.status).toBe(401);
    expect(await errorCode(response)).toBe("stale_signature");
  });

  test("refuses a body that isn't UTF-8 before reading it as JSON", async () => {
    const response = await app.fetch(
      new Request(`${API}/v1/devices`, {
        method: "POST",
        body: new Uint8Array([0x7b, 0xff, 0xfe, 0x7d]),
        headers: { "CF-Connecting-IP": newIp() },
      }),
      env,
    );
    expect(response.status).toBe(400);
    expect(await errorCode(response)).toBe("invalid_json");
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
      await signedPost("/v1/devices", "x".repeat(MAX_REGISTRATION_BYTES + 1), keys),
      env,
    );
    expect(response.status).toBe(413);
    expect(await errorCode(response)).toBe("too_large");
  });

  test("allows 3 new devices per network a day, while re-keys and other networks go on", async () => {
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

  test("lets only 3 of many parallel registrations from one network through", async () => {
    const ip = newIp();
    const responses = await Promise.all(
      Array.from({ length: 6 }, async () => register(await newKeyPair(), newAndroidId(), ip)),
    );
    expect(responses.map((response) => response.status).sort()).toEqual([
      201, 201, 201, 429, 429, 429,
    ]);
  });

  test("counts IPv6 addresses by their /64", async () => {
    const prefix = newBlock();
    for (const host of ["::1", "::2", ":ab::3"]) {
      expect((await register(await newKeyPair(), newAndroidId(), `${prefix}${host}`)).status).toBe(
        201,
      );
    }
    expect(
      (await register(await newKeyPair(), newAndroidId(), `${prefix}:ffff:0:0:9`)).status,
    ).toBe(429);
    expect((await register(await newKeyPair(), newAndroidId(), `${newBlock()}::1`)).status).toBe(
      201,
    );
  });

  test("counts an IPv4 address mapped into IPv6 as the IPv4 address", async () => {
    const [a = 0, b = 0] = crypto.getRandomValues(new Uint8Array(2));
    const ip = `198.18.${String(a)}.${String(b)}`;
    for (let index = 0; index < 3; index += 1) {
      expect((await register(await newKeyPair(), newAndroidId(), ip)).status).toBe(201);
    }
    expect((await register(await newKeyPair(), newAndroidId(), `::ffff:${ip}`)).status).toBe(429);
  });

  test("keeps each count under the keyed network hash for a day only", async () => {
    let clock = NOW;
    const later = createApp(() => clock);
    const ip = newIp();
    const registerAt = async () => {
      const keys = await newKeyPair();
      const body = registrationBody(keys, newAndroidId(), clock);
      return later.fetch(
        await signedPost("/v1/devices", body, keys, { "CF-Connecting-IP": ip }),
        env,
      );
    };
    for (let index = 0; index < 3; index += 1) {
      expect((await registerAt()).status).toBe(201);
    }
    expect((await registerAt()).status).toBe(429);
    const hash = await networkHash(
      new Request(API, { headers: { "CF-Connecting-IP": ip } }),
      env.IP_HASH_SECRET,
    );
    const counted = () =>
      env.DB.prepare("SELECT network FROM registrations WHERE network = ?").bind(hash).all();
    expect((await counted()).results).toHaveLength(3);
    const { results } = await env.DB.prepare("SELECT network FROM registrations").all<{
      network: string;
    }>();
    expect(results.some((row) => row.network.includes(ip))).toBe(false);
    clock = new Date(NOW.getTime() + DAY_MS + 1000);
    expect((await registerAt()).status).toBe(201);
    expect((await counted()).results).toHaveLength(1);
  });

  test("answers 405 to other methods", async () => {
    const response = await app.fetch(new Request(`${API}/v1/devices`), env);
    expect(response.status).toBe(405);
  });
});
