import { gzipSync } from "node:zlib";

import {
  intakeResultSchema,
  type DeviceKey,
  type IntakeResult,
  type PendingSession,
  type Session,
  type Submission,
} from "@muninn/shared";

import type { ApiAccess } from "../api.js";
import type { HttpResponse } from "../releases.js";

const API = "https://api.test";
export const ARRIVED = "2026-12-10T12:00:00.000Z";
const PAGE = 50;
const HTTP = { ok: 200, badRequest: 400, notFound: 404, serverError: 500 } as const;

async function respond(
  status: number,
  body: unknown,
  bytes = new Uint8Array(),
): Promise<HttpResponse> {
  const buffer = await new Response(bytes).arrayBuffer();
  return {
    ok: status < HTTP.badRequest,
    status,
    headers: new Headers(),
    json: () => Promise.resolve(body),
    arrayBuffer: () => Promise.resolve(buffer),
  };
}

export interface FakeOptions {
  /** The sessions the export sends. */
  readonly pool?: readonly Session[];
  readonly hiddenDevices?: readonly DeviceKey[];
  /** Status codes to answer instead of a session's file. */
  readonly rawStatus?: Readonly<Record<string, number>>;
  /** Ids whose file read fails as a network error would. */
  readonly rawUnreachable?: ReadonlySet<string>;
  /** Ids whose result post fails with HTTP 500. */
  readonly failReport?: ReadonlySet<string>;
  /** Sessions on each page of the pending list. */
  readonly pageSize?: number;
}

interface FakeApi {
  readonly exportAccess: ApiAccess;
  readonly intakeAccess: ApiAccess;
  /** Each result the API took, by session id. */
  readonly reported: ReadonlyMap<string, IntakeResult>;
  readonly rawReads: readonly string[];
}

/** An API holding pending sessions in memory. It checks each result against the Worker's schema. */
export function fakeApi(submissions: readonly Submission[], options: FakeOptions = {}): FakeApi {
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
  const fetcher = (url: string, init: { method?: string; body?: string }) => {
    const { pathname, searchParams } = new URL(url);
    const method = init.method ?? "GET";
    if (pathname.startsWith("/v1/export/")) {
      return pathname === "/v1/export/sessions"
        ? respond(HTTP.ok, { sessions: options.pool ?? [], next: null })
        : respond(HTTP.ok, { hiddenDevices: options.hiddenDevices ?? [] });
    }
    if (pathname === "/v1/intake/pending") {
      const after = searchParams.get("after") ?? "";
      const listed = [...pending.values()]
        .filter((session) => session.id > after)
        .sort((left, right) => (left.id < right.id ? -1 : 1));
      const page = listed.slice(0, options.pageSize ?? PAGE);
      const next = listed.length > page.length ? (page.at(-1)?.id ?? null) : null;
      return respond(HTTP.ok, { sessions: page, next });
    }
    const raw = /^\/v1\/intake\/sessions\/([^/]+)\/raw$/.exec(pathname)?.[1];
    if (raw !== undefined) {
      rawReads.push(raw);
      if (options.rawUnreachable?.has(raw) === true) {
        return Promise.reject(new TypeError("fetch failed"));
      }
      const status = options.rawStatus?.[raw];
      return status === undefined ? respond(HTTP.ok, null, files.get(raw)) : respond(status, {});
    }
    const posted = /^\/v1\/intake\/sessions\/([^/]+)$/.exec(pathname)?.[1];
    if (method === "POST" && posted !== undefined) {
      if (options.failReport?.has(posted) === true) {
        return respond(HTTP.serverError, {});
      }
      const parsed = intakeResultSchema.safeParse(JSON.parse(init.body ?? ""));
      if (!parsed.success) {
        return respond(HTTP.badRequest, {});
      }
      const result = parsed.data;
      reported.set(posted, result);
      pending.delete(posted);
      return respond(HTTP.ok, { id: posted, status: result.status });
    }
    return respond(HTTP.notFound, {});
  };
  const access = (token: string): ApiAccess => ({ base: API, token, fetcher });
  return {
    exportAccess: access("export"),
    intakeAccess: access("intake"),
    reported,
    rawReads,
  };
}
