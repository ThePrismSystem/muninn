import { z } from "zod";

import { deviceKey, devicePseudonym, slug, text } from "../fields.js";
import { SESSION_STATUSES, sessionSchema } from "../runs/schema.js";

/** Android's ID for an app: a 64-bit number in lowercase hex. */
const ANDROID_ID = /^[0-9a-f]{1,16}$/;
const BASE64 = /^[A-Za-z0-9+/]+={0,2}$/;
/** A P-256 public key in SubjectPublicKeyInfo form is 124 base64 characters. */
const PUBLIC_KEY_MAX = 200;

/** The largest request body the Worker reads: under D1's 2,000,000-byte row limit. */
export const MAX_BODY_BYTES = 1_500_000;

/** POST /v1/devices. The app signs this body with the private half of publicKey. */
export const registrationSchema = z.strictObject({
  androidId: z.string().regex(ANDROID_ID, "must be up to 16 lowercase hex characters"),
  publicKey: z.string().max(PUBLIC_KEY_MAX).regex(BASE64, "must be base64"),
  signedAt: z.iso.datetime(),
});
export type Registration = z.infer<typeof registrationSchema>;

export const registeredSchema = z.strictObject({ deviceKey });

/** POST /v1/sessions answers with the stored status; a retry can find a hidden one. */
export const acceptedSchema = z.strictObject({ id: z.uuid(), status: z.enum(SESSION_STATUSES) });

export const API_ERROR_CODES = [
  "invalid_json",
  "invalid_body",
  "too_large",
  "unknown_device",
  "bad_signature",
  "stale_signature",
  "invalid_session",
  "daily_limit",
  "registration_limit",
  "conflict",
  "unauthorized",
  "not_found",
  "method_not_allowed",
] as const;
export type ApiErrorCode = (typeof API_ERROR_CODES)[number];

const issueSchema = z.strictObject({ path: z.string(), message: text });
export type Issue = z.infer<typeof issueSchema>;

export const apiErrorSchema = z.strictObject({
  error: z.enum(API_ERROR_CODES),
  message: text,
  issues: z.array(issueSchema).optional(),
});

/** GET /v1/export/sessions: one page, and the id to ask for the next one after. */
export const exportPageSchema = z.strictObject({
  sessions: z.array(sessionSchema),
  next: z.uuid().nullable(),
});
export type ExportPage = z.infer<typeof exportPageSchema>;

export const hiddenDevicesSchema = z.strictObject({ hiddenDevices: z.array(deviceKey) });

/** GET /v1/admin/held: a held session, with each pair next to the median that held it. */
export const heldSessionSchema = z.strictObject({
  id: z.uuid(),
  device: devicePseudonym,
  submittedAt: z.iso.datetime(),
  console: slug,
  player: slug,
  game: slug,
  pairs: z.array(
    z.strictObject({
      a: text,
      b: text,
      logRatio: z.number(),
      medianLogRatio: z.number().nullable(),
    }),
  ),
});
export type HeldSession = z.infer<typeof heldSessionSchema>;
