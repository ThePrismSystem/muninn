import {
  exportPageSchema,
  heldSessionSchema,
  hiddenDevicesSchema,
  runExportSchema,
  type HeldSession,
  type RunExport,
  type Session,
} from "@muninn/shared";
import { z } from "zod";

import type { Fetcher } from "./releases.js";

/** Where the API is and the bearer token for the endpoints being called. */
export interface ApiAccess {
  readonly base: string;
  readonly token: string;
  readonly fetcher: Fetcher;
}

async function call(access: ApiAccess, method: string, path: string): Promise<unknown> {
  const endpoint = `${method} ${path}`;
  const failure = (reason: unknown): Error =>
    new Error(`${endpoint} failed: ${reason instanceof Error ? reason.message : String(reason)}`);
  const response = await access
    .fetcher(new URL(path, access.base).href, {
      method,
      headers: { Authorization: `Bearer ${access.token}`, "User-Agent": "muninn-scoring" },
    })
    .catch((error: unknown) => {
      throw failure(error);
    });
  if (!response.ok) {
    throw failure(`HTTP ${String(response.status)}`);
  }
  return response.json().catch((error: unknown) => {
    throw failure(error);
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

/** Calls a moderation endpoint that changes a session or a device. */
export async function moderate(access: ApiAccess, path: string): Promise<void> {
  await call(access, "POST", path);
}
