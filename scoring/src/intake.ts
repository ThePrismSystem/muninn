import {
  exportRuns,
  pendingSessions,
  rawSession,
  reportResult,
  ApiCallError,
  type ApiAccess,
} from "./api.js";
import { checkSession } from "./check.js";

import type { RuleCatalog } from "./rules.js";
import type { IntakeResult, PendingSession, Session } from "@muninn/shared";

/** Sessions one run handles at most; the rest wait for the next hour. */
const MAX_PER_RUN = 1_000;
const NOT_FOUND = 404;
const OVER_BUDGET = 503;

export interface IntakeSummary {
  readonly accepted: number;
  readonly held: number;
  readonly refused: number;
  readonly failed: readonly { readonly id: string; readonly reason: string }[];
  /** The R2 read budget ran out, so the run stopped early. */
  readonly outOfBudget: boolean;
}

const LOST: IntakeResult = {
  status: "refused",
  issues: [{ path: "", message: "The session's file was lost; send it again under a new id." }],
};

function reasonOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

/**
 * Checks every pending session, page by page, and reports each result to the API. A
 * session accepted early in the run counts toward the medians for later ones. A session
 * the run can't finish is listed in `failed` and stays pending for the next run.
 */
export async function runIntake(
  exportAccess: ApiAccess,
  intakeAccess: ApiAccess,
  rules: RuleCatalog,
  now: Date,
): Promise<IntakeSummary> {
  const counts = { accepted: 0, held: 0, refused: 0 };
  const failed: { id: string; reason: string }[] = [];
  let page = await pendingSessions(intakeAccess, "");
  if (page.sessions.length === 0) {
    return { ...counts, failed, outOfBudget: false };
  }
  const exported = await exportRuns(exportAccess, now);
  const pool: Session[] = [...exported.sessions];
  const hidden = new Set(exported.hiddenDevices);
  let handled = 0;

  const handle = async (pending: PendingSession): Promise<"stop" | "next"> => {
    let result: IntakeResult;
    try {
      result = checkSession(
        pending,
        await rawSession(intakeAccess, pending.id),
        rules,
        pool,
        hidden,
      );
    } catch (error) {
      if (error instanceof ApiCallError && error.status === OVER_BUDGET) {
        return "stop";
      }
      if (!(error instanceof ApiCallError && error.status === NOT_FOUND)) {
        failed.push({ id: pending.id, reason: reasonOf(error) });
        return "next";
      }
      result = LOST;
    }
    try {
      await reportResult(intakeAccess, pending.id, result);
    } catch (error) {
      failed.push({ id: pending.id, reason: reasonOf(error) });
      return "next";
    }
    counts[result.status] += 1;
    if (result.status === "accepted") {
      pool.push({ ...result.record, submittedAt: pending.submittedAt, status: "accepted" });
    }
    return "next";
  };

  for (;;) {
    for (const pending of page.sessions) {
      if (handled === MAX_PER_RUN) {
        return { ...counts, failed, outOfBudget: false };
      }
      handled += 1;
      if ((await handle(pending)) === "stop") {
        return { ...counts, failed, outOfBudget: true };
      }
    }
    if (page.next === null) {
      return { ...counts, failed, outOfBudget: false };
    }
    page = await pendingSessions(intakeAccess, page.next);
  }
}
