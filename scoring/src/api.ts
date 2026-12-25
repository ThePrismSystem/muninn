import {
  exportPageSchema,
  heldSessionSchema,
  hiddenDevicesSchema,
  pendingPageSchema,
  receivedSchema,
  runExportSchema,
  workerFailuresSchema,
  type HeldSession,
  type IntakeResult,
  type PendingSession,
  type RunExport,
  type Session,
  type WorkerFailures,
} from "@muninn/shared";
import { z } from "zod";

import type { Fetcher, HttpResponse } from "./releases.js";

/** Where the API is and the bearer token for the endpoints being called. */
export interface ApiAccess {
  readonly base: string;
  readonly token: string;
  readonly fetcher: Fetcher;
}

/** A failed API call, with the HTTP status when the API answered. */
export class ApiCallError extends Error {
  constructor(
    message: string,
    readonly status: number | null,
  ) {
    super(message);
  }
}

function failure(endpoint: string, reason: unknown, status: number | null = null): ApiCallError {
  const why = reason instanceof Error ? reason.message : String(reason);
  return new ApiCallError(`${endpoint} failed: ${why}`, status);
}

async function send(
  access: ApiAccess,
  method: string,
  path: string,
  body?: unknown,
): Promise<HttpResponse> {
  const endpoint = `${method} ${path}`;
  const headers: Record<string, string> = {
    Authorization: `Bearer ${access.token}`,
    "User-Agent": "muninn-scoring",
  };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  const response = await access
    .fetcher(new URL(path, access.base).href, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    })
    .catch((error: unknown) => {
      throw failure(endpoint, error);
    });
  if (!response.ok) {
    throw failure(endpoint, `HTTP ${String(response.status)}`, response.status);
  }
  return response;
}

async function call(
  access: ApiAccess,
  method: string,
  path: string,
  body?: unknown,
): Promise<unknown> {
  const response = await send(access, method, path, body);
  return response.json().catch((error: unknown) => {
    throw failure(`${method} ${path}`, error);
  });
}

/** Every stored session, page by page, and the hidden devices, as one run export. */
export async function exportRuns(access: ApiAccess, exportedAt: Date): Promise<RunExport> {
  const sessions: Session[] = [];
  let after: string | null = "";
  while (after !== null) {
    const query = `?after=${encodeURIComponent(after)}`;
    const page = exportPageSchema.parse(await call(access, "GET", `/v1/export/sessions${query}`));
    sessions.push(...page.sessions);
    after = page.next;
  }
  const { hiddenDevices } = hiddenDevicesSchema.parse(
    await call(access, "GET", "/v1/export/hidden-devices"),
  );
  return runExportSchema.parse({ exportedAt: exportedAt.toISOString(), sessions, hiddenDevices });
}

export async function heldSessions(access: ApiAccess): Promise<HeldSession[]> {
  return z.array(heldSessionSchema).parse(await call(access, "GET", "/v1/admin/held"));
}

/** Calls a moderation endpoint that changes a session or a device, and gives its answer. */
export async function moderate(access: ApiAccess, path: string): Promise<unknown> {
  return call(access, "POST", path);
}

/** One page of sessions waiting for the hourly check. */
export async function pendingSessions(
  access: ApiAccess,
  after: string,
): Promise<{ sessions: PendingSession[]; next: string | null }> {
  const query = `?after=${encodeURIComponent(after)}`;
  return pendingPageSchema.parse(await call(access, "GET", `/v1/intake/pending${query}`));
}

/** The Worker's errors and the uploads it refused for the R2 budget, on each recent day. */
export async function workerFailures(access: ApiAccess): Promise<WorkerFailures> {
  return workerFailuresSchema.parse(await call(access, "GET", "/v1/intake/failures"));
}

/** A pending session's stored gzip bytes. */
export async function rawSession(access: ApiAccess, id: string): Promise<Uint8Array> {
  const path = `/v1/intake/sessions/${encodeURIComponent(id)}/raw`;
  const response = await send(access, "GET", path);
  const bytes = await response.arrayBuffer().catch((error: unknown) => {
    throw failure(`GET ${path}`, error);
  });
  return new Uint8Array(bytes);
}

/** Records what the hourly check found for a pending session. */
export async function reportResult(
  access: ApiAccess,
  id: string,
  result: IntakeResult,
): Promise<void> {
  const path = `/v1/intake/sessions/${encodeURIComponent(id)}`;
  receivedSchema.parse(await call(access, "POST", path, result));
}
