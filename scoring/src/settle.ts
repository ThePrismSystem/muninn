import { OTHER_PLAYER, sessionRecordSchema, type RunExport, type Session } from "@muninn/shared";

import { reportResult, type ApiAccess } from "./api.js";
import { holdCheck } from "./hold.js";
import { claimed, type RuleCatalog } from "./rules.js";

/** Drops the fields the export adds, which the Worker refuses in a record. */

interface Settled {
  /** The sessions that got a catalog player, with the status each has now. */
  readonly moved: readonly Session[];
  /** Requests whose player is in the catalog but doesn't suit them. */
  readonly waiting: readonly { readonly id: string; readonly reason: string }[];
  readonly failed: readonly { readonly id: string; readonly reason: string }[];
}

/**
 * Gives each held request the player that has its app's package now, and accepts it or
 * holds it by the usual comparison with other devices. Hidden sessions and devices stay
 * as they are.
 */
export async function settleRequests(
  access: ApiAccess,
  exported: RunExport,
  rules: RuleCatalog,
): Promise<Settled> {
  const hidden = new Set(exported.hiddenDevices);
  const moved: Session[] = [];
  const waiting: { id: string; reason: string }[] = [];
  const failed: { id: string; reason: string }[] = [];
  for (const session of exported.sessions) {
    if (
      session.status !== "held" ||
      session.player !== OTHER_PLAYER ||
      hidden.has(session.deviceKey)
    ) {
      continue;
    }
    const claim = claimed(session, rules);
    if (claim === null) {
      continue;
    }
    if (claim.issues.length > 0) {
      const reason = claim.issues.map((issue) => `${issue.path} ${issue.message}`).join("; ");
      waiting.push({ id: session.id, reason });
      continue;
    }
    const { submittedAt } = claim.session;
    const claimedRecord: Partial<Session> = { ...claim.session };
    delete claimedRecord.submittedAt;
    delete claimedRecord.status;
    const record = sessionRecordSchema.parse(claimedRecord);
    const { hold, pairs } = holdCheck(record, [...exported.sessions, ...moved], hidden, rules);
    try {
      await reportResult(
        access,
        record.id,
        hold ? { status: "held", record, pairs } : { status: "accepted", record },
      );
    } catch (error) {
      failed.push({
        id: record.id,
        reason: error instanceof Error ? error.message : String(error),
      });
      continue;
    }
    moved.push({ ...record, submittedAt, status: hold ? "held" : "accepted" });
  }
  return { moved, waiting, failed };
}
