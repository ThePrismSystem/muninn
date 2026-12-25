import { LOST_FILE_ISSUE_PATH, type Session, type Submission } from "@muninn/shared";
import { describe, expect, test } from "vitest";

import { runIntake } from "./intake.js";
import { ARRIVED, fakeApi } from "./testing/fake-api.js";
import { device, heldRequest, typedSession } from "./testing/fixtures.js";
import { testRules, typedSubmission } from "./testing/submissions.js";

const NOW = new Date("2026-12-10T12:41:00.000Z");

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

const NOTHING = {
  accepted: 0,
  held: 0,
  refused: 0,
  moved: 0,
  waiting: [],
  failed: [],
  outOfBudget: false,
};

describe("runIntake", () => {
  test("checks every pending session and reports each result", async () => {
    const valid = sessionFrom(1);
    const invalid = { ...sessionFrom(5), thorModel: "constructor" };
    const outlier = sessionFrom(6, [10, 50]);
    const api = fakeApi([valid, invalid, outlier], { pool: poolAtRatioOne(2, 3, 4) });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary).toEqual({ ...NOTHING, accepted: 1, held: 1, refused: 1 });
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
    expect(result?.status === "refused" && result.issues).toEqual([
      { path: LOST_FILE_ISSUE_PATH, message: expect.stringMatching(/lost/) as string },
    ]);
  });

  test("keeps going after a report fails, and lists the failure", async () => {
    const first = sessionFrom(1);
    const second = sessionFrom(2);
    const api = fakeApi([first, second], { failReport: new Set([first.id]) });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary.failed).toEqual([{ id: first.id, reason: expect.stringMatching(/HTTP 500/) }]);
    expect(api.reported.get(second.id)?.status).toBe("accepted");
  });

  test("leaves a session pending when its file can't be read", async () => {
    const sessions = [1, 2, 3].map((number) => sessionFrom(number));
    const [broken = "", unreachable = "", fine = ""] = sessions.map((session) => session.id);
    const api = fakeApi(sessions, {
      rawStatus: { [broken]: 500 },
      rawUnreachable: new Set([unreachable]),
    });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary.failed).toEqual([
      { id: broken, reason: expect.stringMatching(/HTTP 500/) },
      { id: unreachable, reason: expect.stringMatching(/fetch failed/) },
    ]);
    expect([...api.reported.keys()]).toEqual([fine]);
  });

  test("checks at most 1,000 sessions in one run", async () => {
    // Refused at the first rule: each accepted session would join the medians the next one
    // is checked against, and 1,000 of those take seconds.
    const sessions = Array.from({ length: 1_001 }, (_, index) => ({
      ...sessionFrom(index + 1),
      game: "not-in-the-catalog",
    }));
    const api = fakeApi(sessions, { pageSize: 500 });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(api.reported.size).toBe(1_000);
    expect(api.reported.has(sessions[1_000]?.id ?? "")).toBe(false);
    expect(summary.outOfBudget).toBe(false);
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

  test("moves a request to its player before checking the pending sessions", async () => {
    const request = heldRequest(4, "dev.eden.duo");
    const outlier = sessionFrom(5, [10, 50]);
    const api = fakeApi([outlier], { pool: [...poolAtRatioOne(2, 3), request] });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary).toEqual({ ...NOTHING, moved: 1, held: 1 });
    expect(api.reported.get(request.id)?.status).toBe("accepted");
  });

  test("looks at held requests when nothing is pending", async () => {
    const request = heldRequest(4, "dev.eden.duo");
    const api = fakeApi([], { pool: [request] });
    const summary = await runIntake(api.exportAccess, api.intakeAccess, testRules, NOW);
    expect(summary).toEqual({ ...NOTHING, moved: 1 });
  });
});
