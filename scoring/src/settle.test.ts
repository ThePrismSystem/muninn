import { describe, expect, test } from "vitest";

import { settleRequests } from "./settle.js";
import { fakeApi } from "./testing/fake-api.js";
import { device, heldRequest, typedSession } from "./testing/fixtures.js";
import { testRules } from "./testing/submissions.js";

import type { FakeOptions } from "./testing/fake-api.js";
import type { Session } from "@muninn/shared";

function settle(pool: Session[], options: FakeOptions = {}) {
  const api = fakeApi([], options);
  const exported = {
    exportedAt: "2026-12-10T12:41:00.000Z",
    sessions: pool,
    hiddenDevices: [...(options.hiddenDevices ?? [])],
  };
  return { api, result: settleRequests(api.intakeAccess, exported, testRules) };
}

const others = [2, 3, 4].map((number) =>
  typedSession({
    device: device(number),
    runs: [
      { driver: "stock", fps: 10 },
      { driver: "purple-turnip@v25.1.0", fps: 10 },
    ],
  }),
);

describe("settleRequests", () => {
  test("moves a request to the player that has its package now", async () => {
    const request = heldRequest(1, "dev.eden.duo");
    const { api, result } = settle([request]);
    const { moved, waiting, failed } = await result;
    const { submittedAt, status, app, ...stored } = request;
    expect({ submittedAt, status, app }).toBeDefined();
    expect(api.reported.get(request.id)).toEqual({
      status: "accepted",
      record: { ...stored, player: "eden-duo" },
    });
    expect(moved.map((session) => [session.id, session.player, session.status])).toEqual([
      [request.id, "eden-duo", "accepted"],
    ]);
    expect(moved[0]?.submittedAt).toBe(request.submittedAt);
    expect({ waiting, failed }).toEqual({ waiting: [], failed: [] });
  });

  test("holds one that's far from the other devices' median, under its player", async () => {
    const request = heldRequest(1, "dev.eden.duo", {}, 50);
    const { api, result } = settle([...others, request]);
    expect((await result).moved.map((session) => session.status)).toEqual(["held"]);
    const reported = api.reported.get(request.id);
    expect(reported?.status === "held" && reported.pairs[0]?.medianLogRatio).toBe(0);
    expect(reported?.status === "held" && reported.record.player).toBe("eden-duo");
  });

  test("counts a request it moved toward the next one's median", async () => {
    const third = heldRequest(1, "dev.eden.duo");
    const outlier = heldRequest(5, "dev.eden.duo", {}, 50);
    const { result } = settle([...others.slice(0, 2), third, outlier]);
    expect((await result).moved.map((session) => session.status)).toEqual(["accepted", "held"]);
  });

  test("leaves a request held when its player doesn't suit it, and says why", async () => {
    const request = heldRequest(1, "dev.eden.duo", { console: "3ds" });
    const { api, result } = settle([request]);
    expect(await result).toEqual({
      moved: [],
      waiting: [{ id: request.id, reason: "player doesn't run this console" }],
      failed: [],
    });
    expect(api.reported.size).toBe(0);
  });

  test("leaves every other session alone", async () => {
    const pool = [
      heldRequest(1, "org.example.vita.next"),
      heldRequest(1, "dev.eden.duo", { status: "hidden" }),
      heldRequest(6, "dev.eden.duo"),
      { ...others[0], status: "held" } as Session,
    ];
    const { api, result } = settle(pool, { hiddenDevices: [device(6)] });
    expect(await result).toEqual({ moved: [], waiting: [], failed: [] });
    expect(api.reported.size).toBe(0);
  });

  test("keeps going after a report fails, and lists the failure", async () => {
    const first = heldRequest(1, "dev.eden.duo");
    const second = heldRequest(2, "dev.eden.duo");
    const { result } = settle([first, second], { failReport: new Set([first.id]) });
    const { moved, failed } = await result;
    expect(failed).toEqual([{ id: first.id, reason: expect.stringMatching(/HTTP 500/) }]);
    expect(moved.map((session) => session.id)).toEqual([second.id]);
  });
});
