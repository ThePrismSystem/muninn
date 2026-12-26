import { z } from "zod";

import { deviceKey, devicePseudonym, sessionId, slug, text } from "../fields.js";
import {
  SESSION_STATUSES,
  requestedAppSchema,
  sessionRecordSchema,
  sessionSchema,
} from "../runs/schema.js";

/** Android's ID for an app: a 64-bit number in lowercase hex. */
const ANDROID_ID = /^[0-9a-f]{1,16}$/;
const BASE64 = /^[A-Za-z0-9+/]+={0,2}$/;
/** A P-256 public key in SubjectPublicKeyInfo form is 124 base64 characters. */
const PUBLIC_KEY_MAX = 200;

/** The largest registration body the Worker reads: its three fields at their longest, with
 *  room to spare, are about 300 bytes. */
export const MAX_REGISTRATION_BYTES = 1_024;
/** The most a session may unpack to, and the largest JSON body the Worker reads. Twelve
 *  runs at 120 FPS are about 1 MB. */
export const MAX_BODY_BYTES = 1_500_000;
/** The largest gzip body a session upload may be. Twelve runs at 120 FPS compress to
 *  about 0.47 MB. */
export const MAX_UPLOAD_BYTES = 1_000_000;

/** POST /v1/devices. The app signs this body with the private half of publicKey. */
export const registrationSchema = z.strictObject({
  androidId: z.string().regex(ANDROID_ID, "must be up to 16 lowercase hex characters"),
  publicKey: z.string().max(PUBLIC_KEY_MAX).regex(BASE64, "must be base64"),
  signedAt: z.iso.datetime(),
});
export type Registration = z.infer<typeof registrationSchema>;

export const registeredSchema = z.strictObject({ deviceKey });
export type Registered = z.infer<typeof registeredSchema>;

/** How a session upload, a retry or a reported result answers: the session's status. */
export const receivedSchema = z.strictObject({ id: sessionId, status: z.enum(SESSION_STATUSES) });
export type Received = z.infer<typeof receivedSchema>;

export const API_ERROR_CODES = [
  "invalid_json",
  "invalid_body",
  "too_large",
  "unknown_device",
  "bad_signature",
  "stale_signature",
  "daily_limit",
  "over_budget",
  "registration_limit",
  "rate_limited",
  "conflict",
  "unauthorized",
  "not_found",
  "method_not_allowed",
  "internal",
] as const;
export type ApiErrorCode = (typeof API_ERROR_CODES)[number];

export const issueSchema = z.strictObject({ path: z.string(), message: text });

/** The path of the one issue on a session refused because its file was lost, which the app
 *  offers to send again under a new id. The app's submit/Status.kt holds the same value. */
export const LOST_FILE_ISSUE_PATH = "file";
export type Issue = z.infer<typeof issueSchema>;

export const apiErrorSchema = z.strictObject({
  error: z.enum(API_ERROR_CODES),
  message: text,
  issues: z.array(issueSchema).optional(),
});
export type ApiErrorAnswer = z.infer<typeof apiErrorSchema>;

/** GET /v1/export/sessions: one page, and the id to ask for the next one after. */
export const exportPageSchema = z.strictObject({
  sessions: z.array(sessionSchema),
  next: sessionId.nullable(),
});
export type ExportPage = z.infer<typeof exportPageSchema>;

export const hiddenDevicesSchema = z.strictObject({ hiddenDevices: z.array(deviceKey) });
export type HiddenDevices = z.infer<typeof hiddenDevicesSchema>;

/** POST /v1/admin/devices/<pseudonym>/hide and /show: the device, and whether it's hidden. */
export const deviceVisibilitySchema = z.strictObject({
  device: devicePseudonym,
  hidden: z.boolean(),
});
export type DeviceVisibility = z.infer<typeof deviceVisibilitySchema>;

/** A driver pair's log ratio next to the median of other devices' medians, or null while
 *  too few devices have one. */
export const heldPairSchema = z.strictObject({
  a: text,
  b: text,
  logRatio: z.number(),
  medianLogRatio: z.number().nullable(),
});
export type HeldPair = z.infer<typeof heldPairSchema>;

/** GET /v1/admin/held: a held session, with each pair next to the median that held it. */
export const heldSessionSchema = z.strictObject({
  id: sessionId,
  device: devicePseudonym,
  submittedAt: z.iso.datetime(),
  console: slug,
  player: slug,
  /** The app of a session whose player the catalog lacks. */
  app: requestedAppSchema.nullable(),
  game: slug,
  pairs: z.array(heldPairSchema),
});
export type HeldSession = z.infer<typeof heldSessionSchema>;

/** A session the Worker has stored but the hourly check hasn't reached. */
export const pendingSessionSchema = z.strictObject({
  id: sessionId,
  deviceKey,
  submittedAt: z.iso.datetime(),
});
export type PendingSession = z.infer<typeof pendingSessionSchema>;

/** What the hourly check found: a record to keep, or the issues that refused it. */
export const intakeResultSchema = z.discriminatedUnion("status", [
  z.strictObject({ status: z.literal("accepted"), record: sessionRecordSchema }),
  z.strictObject({
    status: z.literal("held"),
    record: sessionRecordSchema,
    pairs: z.array(heldPairSchema),
  }),
  z.strictObject({ status: z.literal("refused"), issues: z.array(issueSchema).min(1) }),
]);
export type IntakeResult = z.infer<typeof intakeResultSchema>;

/** GET /v1/intake/pending: one page of sessions waiting for the hourly check, and the id
 *  to ask for the next page after. */
export const pendingPageSchema = z.strictObject({
  sessions: z.array(pendingSessionSchema),
  next: sessionId.nullable(),
});
export type PendingPage = z.infer<typeof pendingPageSchema>;

/** GET /v1/sessions/<id>: a session's status, and why it was refused. */
export const sessionStatusSchema = z.strictObject({
  id: sessionId,
  status: z.enum(SESSION_STATUSES),
  issues: z.array(issueSchema).optional(),
});
export type SessionStatusAnswer = z.infer<typeof sessionStatusSchema>;

/** What the Worker counts per UTC day: its own errors, and uploads refused for the R2 budget. */
export const WORKER_FAILURE_KINDS = ["error", "upload_refused"] as const;
export type WorkerFailureKind = (typeof WORKER_FAILURE_KINDS)[number];

/** GET /v1/intake/failures: the last week's counts, by day, with nothing about the requests. */
export const workerFailuresSchema = z.strictObject({
  days: z.array(
    z.strictObject({
      day: z.iso.date(),
      kind: z.enum(WORKER_FAILURE_KINDS),
      count: z.int().positive(),
    }),
  ),
});
export type WorkerFailures = z.infer<typeof workerFailuresSchema>;

/** Every JSON body the Worker answers with, so a handler can't answer in another shape. */
export type ApiAnswer =
  | Registered
  | Received
  | SessionStatusAnswer
  | PendingPage
  | readonly HeldSession[]
  | HiddenDevices
  | DeviceVisibility
  | WorkerFailures
  | ApiErrorAnswer;
