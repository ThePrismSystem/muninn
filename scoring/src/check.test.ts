import { gzipSync } from "node:zlib";

import { MAX_BODY_BYTES, type PendingSession, type Submission } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import { checkSession } from "./check.js";
import { device, typedSession } from "./testing/fixtures.js";
import {
  VITA_NEXT,
  recordedSubmission,
  testRules,
  typedSubmission,
} from "./testing/submissions.js";

const ARRIVED = "2026-12-10T12:00:00.000Z";
const MINUTE_MS = 60_000;
const NONE = new Set<string>();

function gzip(text: string): Uint8Array {
  return gzipSync(Buffer.from(text, "utf8"));
}

function minutesFromArrival(minutes: number): string {
  return new Date(Date.parse(ARRIVED) + minutes * MINUTE_MS).toISOString();
}

function pendingFor(submission: Submission): PendingSession {
  return { id: submission.id, deviceKey: submission.deviceKey, submittedAt: ARRIVED };
}

function check(submission: Submission, pending = pendingFor(submission), pool = []) {
  return checkSession(pending, gzip(JSON.stringify(submission)), testRules, pool, NONE);
}

const valid = typedSubmission({ signedAt: minutesFromArrival(-1) });

describe("checkSession", () => {
  test("accepts a valid session and returns its record", () => {
    const submission = recordedSubmission({ signedAt: minutesFromArrival(-1) });
    const result = check(submission);
    expect(result.status).toBe("accepted");
    expect(result.status === "accepted" && result.record.id).toBe(submission.id);
    expect(JSON.stringify(result)).not.toContain("frameTimesNs");
  });

  test("holds an outlier and returns its pairs", () => {
    const pool = [2, 3, 4].map((number) =>
      typedSession({
        device: device(number),
        runs: [
          { driver: "stock", fps: 10 },
          { driver: "purple-turnip@v25.1.0", fps: 10 },
        ],
      }),
    );
    const outlier = typedSubmission({ signedAt: minutesFromArrival(0) }, [10, 50]);
    const result = checkSession(
      pendingFor(outlier),
      gzip(JSON.stringify(outlier)),
      testRules,
      pool,
      NONE,
    );
    expect(result.status).toBe("held");
    expect(result.status === "held" && result.pairs[0]?.medianLogRatio).toBe(0);
  });

  test("holds a session in an app the catalog lacks, and keeps its app", () => {
    const result = check(typedSubmission({ ...VITA_NEXT, signedAt: minutesFromArrival(0) }));
    expect(result.status).toBe("held");
    expect(result.status === "held" && result.record).toMatchObject(VITA_NEXT);
    expect(result.status === "held" && result.pairs[0]?.medianLogRatio).toBeNull();
  });

  test("checks an app the catalog has as its player", () => {
    const app = { ...VITA_NEXT.app, package: "dev.eden.duo" };
    const result = check(
      typedSubmission({ player: "other", app, signedAt: minutesFromArrival(0) }),
    );
    expect(result.status).toBe("accepted");
    expect(result.status === "accepted" && result.record.player).toBe("eden-duo");
    expect(result.status === "accepted" && result.record).not.toHaveProperty("app");
  });

  const notUtf8 = gzipSync(Buffer.from([0x7b, 0xff, 0x7d]));
  const tooBig = gzipSync(Buffer.alloc(MAX_BODY_BYTES + 1, " "));
  test.each([
    ["bytes that aren't gzip", pendingFor(valid), new TextEncoder().encode("{}"), ""],
    ["a gzip that unpacks past MAX_BODY_BYTES", pendingFor(valid), tooBig, ""],
    ["bytes that aren't UTF-8", pendingFor(valid), notUtf8, ""],
    ["text that isn't JSON", pendingFor(valid), gzip("{"), ""],
    [
      "a missing game",
      pendingFor(valid),
      gzip(JSON.stringify({ ...valid, game: undefined })),
      "game",
    ],
    [
      "an id other than the pending one",
      { ...pendingFor(valid), id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11" },
      gzip(JSON.stringify(valid)),
      "id",
    ],
    [
      "a deviceKey other than the pending one",
      { ...pendingFor(valid), deviceKey: device(99) },
      gzip(JSON.stringify(valid)),
      "deviceKey",
    ],
    [
      "a signature 11 minutes before arrival",
      pendingFor(valid),
      gzip(JSON.stringify({ ...valid, signedAt: minutesFromArrival(-11) })),
      "signedAt",
    ],
    [
      "a signature 11 minutes after arrival",
      pendingFor(valid),
      gzip(JSON.stringify({ ...valid, signedAt: minutesFromArrival(11) })),
      "signedAt",
    ],
    [
      "a Thor model named constructor",
      pendingFor(valid),
      gzip(JSON.stringify({ ...valid, thorModel: "constructor" })),
      "thorModel",
    ],
  ])("refuses %s", (_name, pending, bytes, path) => {
    const result = checkSession(pending, bytes, testRules, [], NONE);
    expect(result.status).toBe("refused");
    expect(result.status === "refused" && result.issues.map((issue) => issue.path)).toContain(path);
  });

  test("names the size limit when a session unpacks too large", () => {
    const result = checkSession(pendingFor(valid), tooBig, testRules, [], NONE);
    expect(result.status === "refused" && result.issues[0]?.message).toMatch(/1,500,000 bytes/);
  });

  test("keeps at most 20 issues of at most 200 characters each", () => {
    const noisy = Object.fromEntries(
      Array.from({ length: 30 }, (_unused, index) => [`${"k".repeat(1000)}${String(index)}`, 1]),
    );
    const runs = Array.from({ length: 30 }, () => ({ ...noisy }));
    const bytes = gzip(JSON.stringify({ ...valid, ...noisy, runs }));
    const result = checkSession(pendingFor(valid), bytes, testRules, [], NONE);
    expect(result.status).toBe("refused");
    const issues = result.status === "refused" ? result.issues : [];
    expect(issues.length).toBeLessThanOrEqual(20);
    expect(issues.every((issue) => issue.path.length <= 200 && issue.message.length <= 200)).toBe(
      true,
    );
  });

  test("accepts a session signed 9 minutes before it arrived", () => {
    expect(check({ ...valid, signedAt: minutesFromArrival(-9) }).status).toBe("accepted");
  });
});
