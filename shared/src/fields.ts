import { z } from "zod";

/** Lowercase letters and digits joined by single hyphens. */
export const slug = z
  .string()
  .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, "must be lowercase letters and digits joined by hyphens");

export const text = z.string().min(1);

const LABEL_MAX = 100;

/** Free text the app sends and the dataset publishes: 1 to 100 characters with no
 *  control or invisible format characters (such as bidi overrides and zero-width
 *  spaces, which could disguise published text) and no spaces at either end. */
export const label = z
  .string()
  .min(1)
  .max(LABEL_MAX)
  .regex(/^[^\p{Cc}\p{Cf}]*$/u, "must not contain control or invisible characters")
  .refine((value) => value.trim() === value, "must not start or end with a space");

/** Android's own limit on a package name. */
const PACKAGE_MAX = 255;

export const androidPackage = z
  .string()
  .max(PACKAGE_MAX)
  .regex(/^[A-Za-z]\w*(?:\.[A-Za-z]\w*)+$/, "must be an Android package name");

/** A device key: the keyed hash the Worker stores in place of the Android ID. Never published;
 *  the brand keeps it from standing in for a pseudonym. */
export const deviceKey = z
  .string()
  .regex(/^[0-9a-f]{64}$/, "must be 64 lowercase hex characters")
  .brand<"DeviceKey">();
export type DeviceKey = z.infer<typeof deviceKey>;

/** A device's published name: the first 16 hex characters of the SHA-256 of its key. */
export const devicePseudonym = z
  .string()
  .regex(/^[0-9a-f]{16}$/, "must be 16 lowercase hex characters")
  .brand<"DevicePseudonym">();
export type DevicePseudonym = z.infer<typeof devicePseudonym>;

/**
 * A session id: a lowercase RFC 9562 UUID with its version and variant digits set, as
 * Android's UUID.randomUUID().toString() gives it. The API's routes match this pattern, so
 * every id they take is one every schema accepts.
 */
export const SESSION_ID_PATTERN =
  "[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

export const sessionId = z
  .string()
  .regex(new RegExp(`^${SESSION_ID_PATTERN}$`), "must be a lowercase UUID");

/** Whether no two of `items` share a key, the item itself unless `key` says otherwise. */
export function distinct<T>(
  items: readonly T[],
  key: (item: T) => unknown = (item) => item,
): boolean {
  return new Set(items.map(key)).size === items.length;
}
