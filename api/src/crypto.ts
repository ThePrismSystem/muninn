import {
  deviceKey as deviceKeySchema,
  devicePseudonym,
  type DeviceKey,
  type DevicePseudonym,
} from "@muninn/shared";

const encoder = new TextEncoder();

/** A P-256 coordinate, and so each half of a raw r‖s signature, is 32 bytes. */
const COORDINATE_BYTES = 32;
const DER_SEQUENCE = 0x30;
const DER_INTEGER = 0x02;
/** DER lengths of 128 and up take more than one byte; a P-256 signature never needs them. */
const DER_SHORT_LENGTH_LIMIT = 0x80;
const PSEUDONYM_LENGTH = 16;
const HEX_BASE = 16;

function hex(bytes: ArrayBuffer): string {
  return [...new Uint8Array(bytes)]
    .map((byte) => byte.toString(HEX_BASE).padStart(2, "0"))
    .join("");
}

async function hmacHex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  return hex(await crypto.subtle.sign("HMAC", key, encoder.encode(message)));
}

/** The device key: the keyed hash stored in place of the Android ID. */
export async function deviceKeyFor(androidId: string, secret: string): Promise<DeviceKey> {
  return deviceKeySchema.parse(await hmacHex(secret, androidId));
}

/** The keyed hash a network (an IPv4 address or an IPv6 /64) is counted under. */
export function ipHash(ip: string, secret: string): Promise<string> {
  return hmacHex(secret, ip);
}

/** A device's published name: the first 16 hex characters of the SHA-256 of its key. */
export async function pseudonymFor(deviceKey: DeviceKey): Promise<DevicePseudonym> {
  const digest = hex(await crypto.subtle.digest("SHA-256", encoder.encode(deviceKey)));
  return devicePseudonym.parse(digest.slice(0, PSEUDONYM_LENGTH));
}

function fromBase64(text: string): Uint8Array | null {
  try {
    return Uint8Array.from(atob(text), (character) => character.charCodeAt(0));
  } catch {
    return null;
  }
}

/** Reads one DER INTEGER at offset as a 32-byte big-endian number. */
function readInteger(der: Uint8Array, offset: number): { value: Uint8Array; next: number } | null {
  const length = der[offset + 1];
  if (der[offset] !== DER_INTEGER || length === undefined || length === 0) {
    return null;
  }
  const start = offset + 2;
  const next = start + length;
  if (next > der.length) {
    return null;
  }
  let bytes = der.slice(start, next);
  if (bytes.length === COORDINATE_BYTES + 1) {
    if (bytes[0] !== 0) {
      return null;
    }
    bytes = bytes.slice(1);
  }
  if (bytes.length > COORDINATE_BYTES) {
    return null;
  }
  const value = new Uint8Array(COORDINATE_BYTES);
  value.set(bytes, COORDINATE_BYTES - bytes.length);
  return { value, next };
}

/** Turns a DER ECDSA signature, as Android's keystore makes it, into raw r‖s. */
export function derToRaw(der: Uint8Array): Uint8Array | null {
  const length = der[1];
  if (
    der[0] !== DER_SEQUENCE ||
    length === undefined ||
    length >= DER_SHORT_LENGTH_LIMIT ||
    length !== der.length - 2
  ) {
    return null;
  }
  const r = readInteger(der, 2);
  const s = r === null ? null : readInteger(der, r.next);
  if (r === null || s?.next !== der.length) {
    return null;
  }
  const raw = new Uint8Array(COORDINATE_BYTES * 2);
  raw.set(r.value);
  raw.set(s.value, COORDINATE_BYTES);
  return raw;
}

/** True when signature (base64 DER) signs body under publicKey (base64 SPKI). Never throws. */
export async function verifySignature(
  publicKey: string,
  signature: string,
  body: ArrayBuffer,
): Promise<boolean> {
  const spki = fromBase64(publicKey);
  const der = fromBase64(signature);
  const raw = der === null ? null : derToRaw(der);
  if (spki === null || raw === null) {
    return false;
  }
  try {
    const key = await crypto.subtle.importKey(
      "spki",
      spki,
      { name: "ECDSA", namedCurve: "P-256" },
      false,
      ["verify"],
    );
    return await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, raw, body);
  } catch {
    return false;
  }
}

/** Compares a bearer token with the expected one in constant time. */
export function sameToken(given: string | null, expected: string): boolean {
  if (given === null) {
    return false;
  }
  const left = encoder.encode(given);
  const right = encoder.encode(expected);
  return left.length === right.length && crypto.subtle.timingSafeEqual(left, right);
}
