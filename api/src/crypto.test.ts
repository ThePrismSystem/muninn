import { PSEUDONYM_VECTORS } from "@muninn/shared/testing";
import { describe, expect, test } from "vitest";

import jdk from "../../shared/fixtures/jdk-signatures.json";
import { newKeyPair, rawToDer, signBody, toBase64 } from "../test/fixtures.js";

import {
  derToRaw,
  deviceKeyFor,
  ipHash,
  pseudonymFor,
  sameToken,
  verifySignature,
} from "./crypto.js";

const body = await new Response('{"hello":"thor"}').arrayBuffer();

describe("hashes", () => {
  test("a device key is the HMAC-SHA256 of the Android ID under the secret", async () => {
    expect(await deviceKeyFor("abc", "secret")).toBe(
      "9946dad4e00e913fc8be8e5d3f7e110a4a9e832f83fb09c345285d78638d8a0e",
    );
  });

  test("an IP hash is keyed too, and differs from the plain hash", async () => {
    const hash = await ipHash("203.0.113.7", "ip-secret");
    expect(hash).toMatch(/^[0-9a-f]{64}$/);
    expect(hash).not.toBe(await ipHash("203.0.113.7", "other-secret"));
  });

  test.each(PSEUDONYM_VECTORS)(
    "names $deviceKey as $pseudonym, as the dataset publishes it",
    async ({ deviceKey, pseudonym }) => {
      expect(await pseudonymFor(deviceKey)).toBe(pseudonym);
    },
  );
});

/** Signatures the JDK made, as Muninn signs on the phone, with r and s in each DER length. */
describe("a signature the JDK made", () => {
  const signed = Uint8Array.from(atob(jdk.body), (char) => char.charCodeAt(0));

  test.each(jdk.signatures)("verifies with $shape integers", async ({ signature }) => {
    expect(await verifySignature(jdk.publicKey, signature, signed.slice().buffer)).toBe(true);
  });

  test("fails on a body it didn't sign", async () => {
    const changed = signed.slice();
    changed[0] = (changed[0] ?? 0) ^ 1;
    for (const { signature } of jdk.signatures) {
      expect(await verifySignature(jdk.publicKey, signature, changed.buffer)).toBe(false);
    }
  });
});

describe("verifySignature", () => {
  test("accepts a DER signature over the exact body", async () => {
    const keys = await newKeyPair();
    expect(await verifySignature(keys.publicKey, await signBody(body, keys), body)).toBe(true);
  });

  test("refuses a changed body, another key and broken signatures without throwing", async () => {
    const keys = await newKeyPair();
    const other = await newKeyPair();
    const signature = await signBody(body, keys);
    const changed = new Uint8Array(body.slice(0));
    changed[0] = 0x5b;
    expect(await verifySignature(keys.publicKey, signature, changed.buffer)).toBe(false);
    expect(await verifySignature(other.publicKey, signature, body)).toBe(false);
    expect(await verifySignature(keys.publicKey, signature.slice(0, -8), body)).toBe(false);
    expect(await verifySignature(keys.publicKey, "not base64!", body)).toBe(false);
    expect(await verifySignature("bm90IGEga2V5", signature, body)).toBe(false);
  });
});

describe("derToRaw", () => {
  const r31 = new Uint8Array(31).fill(0x11);
  const s33 = new Uint8Array([0x00, ...new Uint8Array(32).fill(0x80)]);

  function der(r: Uint8Array, s: Uint8Array): Uint8Array {
    const length = 2 + r.length + 2 + s.length;
    return new Uint8Array([0x30, length, 0x02, r.length, ...r, 0x02, s.length, ...s]);
  }

  test("pads a short r and drops the sign byte of a long s", () => {
    expect(derToRaw(der(r31, s33))).toEqual(new Uint8Array([0x00, ...r31, ...s33.slice(1)]));
  });

  test("round-trips what the test helper encodes", () => {
    const raw = new Uint8Array(64).map((_value, index) => index * 3);
    expect(derToRaw(rawToDer(raw))).toEqual(raw);
  });

  test.each([
    ["a wrong tag", new Uint8Array([0x31, ...der(r31, s33).slice(1)])],
    ["a wrong length", new Uint8Array([0x30, 0x10, ...der(r31, s33).slice(2)])],
    ["trailing bytes", new Uint8Array([...der(r31, s33), 0x00])],
    ["an integer over 33 bytes", der(new Uint8Array(34).fill(0x11), s33)],
    ["a 33-byte integer without a zero sign byte", der(new Uint8Array(33).fill(0x11), s33)],
    ["a missing s", new Uint8Array([0x30, 2 + r31.length, 0x02, r31.length, ...r31])],
    [
      "an s whose length runs past the end",
      new Uint8Array([...der(r31, s33).slice(0, 4 + r31.length + 1), s33.length + 1, ...s33]),
    ],
    ["nothing", new Uint8Array()],
  ])("refuses %s", (_name, bytes) => {
    expect(derToRaw(bytes)).toBeNull();
  });
});

describe("sameToken", () => {
  test("matches only the exact token", () => {
    expect(sameToken("secret-token", "secret-token")).toBe(true);
    expect(sameToken(null, "secret-token")).toBe(false);
    expect(sameToken("secret", "secret-token")).toBe(false);
    expect(sameToken("secret-tokeN", "secret-token")).toBe(false);
  });
});

test("toBase64 is standard base64", () => {
  expect(toBase64(new Uint8Array([0xfb, 0xff]))).toBe("+/8=");
});
