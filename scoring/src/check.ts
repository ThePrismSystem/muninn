import { gunzipSync } from "node:zlib";

import {
  MAX_BODY_BYTES,
  OTHER_PLAYER,
  submissionSchema,
  toRecord,
  type IntakeResult,
  type Issue,
  type PendingSession,
  type Session,
} from "@muninn/shared";

import { holdCheck } from "./hold.js";
import { identified, sessionIssues, type RuleCatalog } from "./rules.js";

const FRESH_MINUTES = 10;
const MINUTE_MS = 60_000;
/** Enough to show what's wrong while keeping a refusal small: Zod's messages can echo a
 *  session's own keys, which a hostile session can make megabytes long. */
const MAX_ISSUES = 20;
const MAX_ISSUE_CHARS = 200;

function cut(text: string): string {
  return text.length > MAX_ISSUE_CHARS ? text.slice(0, MAX_ISSUE_CHARS) : text;
}

function refused(issues: readonly Issue[]): IntakeResult {
  return {
    status: "refused",
    issues: issues
      .slice(0, MAX_ISSUES)
      .map((issue) => ({ path: cut(issue.path), message: cut(issue.message) })),
  };
}

function whole(message: string): IntakeResult {
  return refused([{ path: "", message }]);
}

/** The session's JSON, or the reason the stored bytes can't be read. */
function unpack(gzipped: Uint8Array): { readonly json: unknown } | IntakeResult {
  let unpacked: Buffer;
  try {
    unpacked = gunzipSync(gzipped, { maxOutputLength: MAX_BODY_BYTES });
  } catch (error) {
    return whole(
      error instanceof RangeError
        ? `The session unpacks to more than ${MAX_BODY_BYTES.toLocaleString("en-US")} bytes.`
        : "The session isn't gzip.",
    );
  }
  let text: string;
  try {
    text = new TextDecoder("utf-8", { fatal: true }).decode(unpacked);
  } catch {
    return whole("The session isn't UTF-8.");
  }
  try {
    const json: unknown = JSON.parse(text);
    return { json };
  } catch {
    return whole("The session isn't JSON.");
  }
}

/**
 * Runs every check the spec sets on a stored session's bytes, then holds it if a driver
 * pair is far from other devices' medians or the catalog lacks its app. Never throws on bad input: anything wrong
 * becomes a refusal naming its issues.
 */
export function checkSession(
  pending: PendingSession,
  gzipped: Uint8Array,
  rules: RuleCatalog,
  pool: readonly Session[],
  hiddenDevices: ReadonlySet<string>,
): IntakeResult {
  const unpacked = unpack(gzipped);
  if (!("json" in unpacked)) {
    return unpacked;
  }
  const parsed = submissionSchema.safeParse(unpacked.json);
  if (!parsed.success) {
    return refused(
      parsed.error.issues.map((issue) => ({
        path: issue.path.map(String).join("."),
        message: issue.message,
      })),
    );
  }
  const submission = identified(parsed.data, rules);
  const issues: Issue[] = [];
  if (submission.id !== pending.id) {
    issues.push({ path: "id", message: "doesn't match the address it was sent to" });
  }
  if (submission.deviceKey !== pending.deviceKey) {
    issues.push({ path: "deviceKey", message: "doesn't match the device that signed it" });
  }
  const skewMs = Math.abs(Date.parse(submission.signedAt) - Date.parse(pending.submittedAt));
  if (skewMs > FRESH_MINUTES * MINUTE_MS) {
    issues.push({
      path: "signedAt",
      message: `is more than ${String(FRESH_MINUTES)} minutes from when the session arrived; check the device's clock`,
    });
  }
  issues.push(...sessionIssues(submission, rules));
  if (issues.length > 0) {
    return refused(issues);
  }
  const record = toRecord(submission);
  const { hold, pairs } = holdCheck(record, pool, hiddenDevices, rules);
  return hold || record.player === OTHER_PLAYER
    ? { status: "held", record, pairs }
    : { status: "accepted", record };
}
