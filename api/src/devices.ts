import { MAX_REGISTRATION_BYTES, registrationSchema } from "@muninn/shared";

import { deviceKeyFor, ipHash, pseudonymFor, verifySignature } from "./crypto.js";
import {
  apiError,
  json,
  parseBody,
  readBody,
  SIGNATURE_HEADER,
  staleSignature,
  STATUS,
} from "./http.js";

import type { Env, Handler } from "./app.js";

/** New devices one network may register in a day. */
const DEVICES_PER_NETWORK = 3;
const DAY_MS = 86_400_000;
const IPV6_GROUPS = 8;
/** One host usually gets a whole /64, so IPv6 addresses count by their first 4 groups. */
const IPV6_PREFIX_GROUPS = 4;
const HEX = 16;

/** The address, or its /64 for IPv6, that registrations are counted under. */
function addressBlock(ip: string): string {
  if (ip.includes(".")) {
    // An IPv4 address, or one mapped into IPv6 (::ffff:198.18.0.1), counts as the IPv4 address.
    return ip.slice(ip.lastIndexOf(":") + 1);
  }
  if (!ip.includes(":")) {
    return ip;
  }
  const [head = "", tail] = ip.split("::");
  const headGroups = head === "" ? [] : head.split(":");
  const tailGroups = tail === undefined || tail === "" ? [] : tail.split(":");
  const zeros = IPV6_GROUPS - headGroups.length - tailGroups.length;
  const groups = [
    ...headGroups,
    ...Array.from({ length: Math.max(zeros, 0) }, () => "0"),
    ...tailGroups,
  ];
  const prefix = groups
    .slice(0, IPV6_PREFIX_GROUPS)
    .map((group) => Number.parseInt(group, HEX).toString(HEX));
  return `${prefix.join(":")}::/64`;
}

/** The caller's network (its address, or its /64 for IPv6) as a keyed hash. */
export function networkHash(request: Request, secret: string): Promise<string> {
  return ipHash(addressBlock(request.headers.get("CF-Connecting-IP") ?? "unknown"), secret);
}

/**
 * Counts a new device against its network; false when the network has registered its limit
 * in the last day. One conditional insert, so parallel registrations can't pass it together.
 */
async function countRegistration(request: Request, env: Env, now: Date): Promise<boolean> {
  const network = await networkHash(request, env.IP_HASH_SECRET);
  const since = new Date(now.getTime() - DAY_MS).toISOString();
  const [, counted] = await env.DB.batch([
    env.DB.prepare("DELETE FROM registrations WHERE registered_at <= ?").bind(since),
    env.DB.prepare(
      `INSERT INTO registrations (network, registered_at)
       SELECT ?1, ?2
       WHERE (SELECT COUNT(*) FROM registrations WHERE network = ?1 AND registered_at > ?3) < ?4`,
    ).bind(network, now.toISOString(), since, DEVICES_PER_NETWORK),
  ]);
  return (counted?.meta.changes ?? 0) > 0;
}

/** POST /v1/devices: registers a device, or takes a new key for a known one. */
export const registerDevice: Handler = async (request, env, context) => {
  const body = await readBody(request, MAX_REGISTRATION_BYTES);
  if (body instanceof Response) {
    return body;
  }
  const registration = parseBody(body.text, registrationSchema);
  if (registration instanceof Response) {
    return registration;
  }
  const signature = request.headers.get(SIGNATURE_HEADER) ?? "";
  if (!(await verifySignature(registration.publicKey, signature, body.bytes))) {
    return apiError(
      "bad_signature",
      "The body isn't signed by the key it registers.",
      STATUS.unauthorized,
    );
  }
  const now = context.now();
  const stale = staleSignature(registration.signedAt, now);
  if (stale !== null) {
    return stale;
  }
  const deviceKey = await deviceKeyFor(registration.androidId, env.DEVICE_KEY_SECRET);
  const stamp = now.toISOString();
  const known = await env.DB.prepare("SELECT 1 FROM devices WHERE device_key = ?")
    .bind(deviceKey)
    .first();
  if (known !== null) {
    await env.DB.prepare("UPDATE devices SET public_key = ?, rekeyed_at = ? WHERE device_key = ?")
      .bind(registration.publicKey, stamp, deviceKey)
      .run();
    return json({ deviceKey });
  }
  if (!(await countRegistration(request, env, now))) {
    return apiError(
      "registration_limit",
      `This network has registered ${String(DEVICES_PER_NETWORK)} new devices today.`,
      STATUS.tooMany,
    );
  }
  await env.DB.prepare(
    `INSERT INTO devices (device_key, pseudonym, public_key, registered_at) VALUES (?, ?, ?, ?)
     ON CONFLICT (device_key) DO UPDATE SET public_key = excluded.public_key, rekeyed_at = excluded.registered_at`,
  )
    .bind(deviceKey, await pseudonymFor(deviceKey), registration.publicKey, stamp)
    .run();
  return json({ deviceKey }, STATUS.created);
};
