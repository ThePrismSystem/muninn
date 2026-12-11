import { gzipSync } from "node:zlib";

import { describe, expect, test } from "vitest";

import { runIntake } from "./intake.js";
import { device, typedSession } from "./testing/fixtures.js";
import { testRules, typedSubmission } from "./testing/submissions.js";

import type { ApiAccess } from "./api.js";
import type { HttpResponse } from "./releases.js";
import type { IntakeResult, PendingSession, Session, Submission } from "@muninn/shared";

const API = "https://api.test";
const ARRIVED = "2026-12-10T12:00:00.000Z";
const NOW = new Date("2026-12-10T12:41:00.000Z");
const PAGE = 50;

async function respond(
  status: number,
  body: unknown,
  bytes = new Uint8Array(),
): Promise<HttpResponse> {
  const buffer = await new Response(bytes).arrayBuffer();
  return {
    ok: status < 400,
    status,
    headers: new Headers(),
    json: () => Promise.resolve(body),
    arrayBuffer: () => Promise.resolve(buffer),
  };
}

interface FakeOptions {
  readonly pool?: readonly Session[];
  /** Status codes to answer instead of a session's file. */
  readonly rawStatus?: Readonly<Record<string, number>>;
  /** Ids whose result post fails with HTTP 500. */
  readonly failReport?: ReadonlySet<string>;
  /** Sessions on each page of the pending list. */
  readonly pageSize?: number;
}

/** An API holding pending sessions in memory, answering the intake and export calls. */
function fakeApi(submissions: readonly Submission[], options: FakeOptions = {}) {
  const pending = new Map<string, PendingSession>(
    submissions.map((submission) => [
      submission.id,
      { id: submission.id, deviceKey: submission.deviceKey, submittedAt: ARRIVED },
    ]),
  );
  const files = new Map(
    submissions.map((submission) => [
      submission.id,
      gzipSync(Buffer.from(JSON.stringify(submission), "utf8")),
    ]),
  );
  const reported = new Map<string, IntakeResult>();
  const rawReads: string[] = [];
  const exportCalls: string[] = [];
  const fetcher = (url: string, init: { method?: string; body?: string }) => {
    const { pathname, searchParams } = new URL(url);
    const method = init.method ?? "GET";
    if (pathname.startsWith("/v1/export/")) {
      exportCalls.push(pathname);
      return pathname === "/v1/export/sessions"
        ? respond(200, { sessions: options.pool ?? [], next: null })
        : respond(200, { hiddenDevices: [] });
    }
    if (pathname === "/v1/intake/pending") {
      const after = searchParams.get("after") ?? "";
      const listed = [...pending.values()]
        .filter((session) => session.id > after)
        .sort((left, right) => (left.id < right.id ? -1 : 1));
      const page = listed.slice(0, options.pageSize ?? PAGE);
      const next = listed.length > page.length ? (page.at(-1)?.id ?? null) : null;
      return respond(200, { sessions: page, next });
    }
    const raw = /^\/v1\/intake\/sessions\/([^/]+)\/raw$/.exec(pathname)?.[1];
    if (raw !== undefined) {
      rawReads.push(raw);
      const status = options.rawStatus?.[raw];
      return status === undefined ? respond(200, null, files.get(raw)) : respond(status, {});
    }
    const posted = /^\/v1\/intake\/sessions\/([^/]+)$/.exec(pathname)?.[1];
    if (method === "POST" && posted !== undefined) {
      if (options.failReport?.has(posted) === true) {
        return respond(500, {});
      }
      const result = JSON.parse(init.body ?? "") as IntakeResult;
      reported.set(posted, result);
      pending.delete(posted);
      return respond(200, { id: posted, status: result.status });
    }
    return respond(404, {});
  };
  const access = (token: string): ApiAccess => ({ base: API, token, fetcher });
  return {
    exportAccess: access("export"),
    intakeAccess: access("intake"),
    reported,
    rawReads,
    exportCalls,
  };
}

const ID_DIGITS = 12;

/** A session from device `number`, with an id that sorts by that number. */
function sessionFrom(number: number, fps: readonly [number, number] = [30, 30]): Submission {
  const id = `00000000-0000-4000-8000-${String(number).padStart(ID_DIGITS, "0")}`;
  return typedSubmission({ id, deviceKey: device(number), signedAt: ARRIVED }, fps);
}

function poolAtRatioOne(...numbers: number[]): Session[] {
  return numbers.map((number) =>
    typedSession({
      device: device(number),
      runs: [
        { driver: "stock", fps: 10 },
        { driver: "purple-turnip@v25.1.0", fps: 10 },
      ],
    }),
  );
}

describe("runIntake", () => {
  test("checks every pending session and reports each result", async () => {
    const valid = sessionFrom(1);
    const invalid = { ...sessionFrom(5), thorModel: "constructor" };
    const outlier = sessionFrom(6, [10, 50]);
    const api = fakeApi([valid, invalid, outlier], { pool: poolAtRatioOne(2, 3, 4) });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary).toEqual({ accepted: 1, held: 1, refused: 1, failed: [], outOfBudget: false });
    expect(api.reported.get(valid.id)?.status).toBe("accepted");
    expect(api.reported.get(invalid.id)?.status).toBe("refused");
    expect(api.reported.get(outlier.id)?.status).toBe("held");
  });

  test("counts a session accepted earlier in the run toward later medians", async () => {
    const third = sessionFrom(4, [10, 10]);
    const outlier = sessionFrom(5, [10, 50]);
    const api = fakeApi([third, outlier], { pool: poolAtRatioOne(2, 3) });
    await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(api.reported.get(third.id)?.status).toBe("accepted");
    expect(api.reported.get(outlier.id)?.status).toBe("held");
  });

  test("refuses a session whose file is missing", async () => {
    const lost = sessionFrom(1);
    const api = fakeApi([lost], { rawStatus: { [lost.id]: 404 } });
    await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    const result = api.reported.get(lost.id);
    expect(result?.status).toBe("refused");
    expect(result?.status === "refused" && result.issues[0]?.message).toMatch(/lost/);
  });

  test("keeps going after a report fails, and lists the failure", async () => {
    const first = sessionFrom(1);
    const second = sessionFrom(2);
    const api = fakeApi([first, second], { failReport: new Set([first.id]) });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary.failed).toEqual([{ id: first.id, reason: expect.stringMatching(/HTTP 500/) }]);
    expect(api.reported.get(second.id)?.status).toBe("accepted");
  });

  test("stops reading files once the budget is used up", async () => {
    const sessions = [sessionFrom(1), sessionFrom(2), sessionFrom(3)];
    const api = fakeApi(sessions, { rawStatus: { [sessions[1]?.id ?? ""]: 503 } });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary.outOfBudget).toBe(true);
    expect(api.rawReads).toEqual([sessions[0]?.id, sessions[1]?.id]);
  });

  test("pages through the pending sessions, past ones it can't finish", async () => {
    const sessions = [1, 2, 3, 4].map((number) => sessionFrom(number));
    const stuck = new Set(sessions.map((session) => session.id).slice(0, 2));
    const api = fakeApi(sessions, { pageSize: 1, failReport: stuck });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary.failed).toHaveLength(2);
    expect(summary.accepted).toBe(2);
    expect(api.rawReads).toHaveLength(4);
  });

  test("skips the export when nothing is pending", async () => {
    const api = fakeApi([]);
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary).toEqual({ accepted: 0, held: 0, refused: 0, failed: [], outOfBudget: false });
    expect(api.exportCalls).toEqual([]);
  });
});
