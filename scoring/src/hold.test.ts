import { describe, expect, test } from "vitest";

import { holdCheck } from "./hold.js";
import { device, typedSession, type SessionChanges } from "./testing/fixtures.js";
import { testRules } from "./testing/submissions.js";

import type { Session } from "@muninn/shared";

const NONE = new Set<string>();

/** A typed session from a device where purple-turnip ran at `ratio` times stock's speed. */
function compared(deviceNumber: number, ratio: number, changes: SessionChanges = {}): Session {
  const stockFps = 10;
  return {
    ...typedSession({
      device: device(deviceNumber),
      runs: [
        { driver: "stock", fps: stockFps },
        { driver: "purple-turnip@v1", fps: stockFps * ratio },
      ],
    }),
    ...changes,
  };
}

describe("holdCheck", () => {
  test("never holds while fewer than three other devices have compared the pair", () => {
    const pool = [compared(2, 1), compared(3, 1)];
    const { hold, pairs } = holdCheck(compared(1, 5), pool, NONE, testRules);
    expect(hold).toBe(false);
    expect(pairs).toEqual([
      {
        a: "purple-turnip@v1",
        b: "stock",
        logRatio: expect.closeTo(Math.log(5), 10),
        medianLogRatio: null,
      },
    ]);
  });

  test("holds a pair more than three times off the median", () => {
    const pool = [compared(2, 1), compared(3, 1), compared(4, 1)];
    expect(holdCheck(compared(1, 3.1), pool, NONE, testRules).hold).toBe(true);
    expect(holdCheck(compared(1, 2.9), pool, NONE, testRules).hold).toBe(false);
    expect(holdCheck(compared(1, 1 / 3.1), pool, NONE, testRules).hold).toBe(true);
  });

  test("gives each device one vote", () => {
    const flood = Array.from({ length: 10 }, () => compared(2, 5));
    const pool = [...flood, compared(3, 1), compared(4, 1), compared(5, 1)];
    const { hold, pairs } = holdCheck(compared(1, 1), pool, NONE, testRules);
    expect(hold).toBe(false);
    expect(pairs[0]?.medianLogRatio).toBe(0);
  });

  test("leaves out the session's own device, hidden devices, held and hidden sessions, and other games, players, consoles and GPU groups", () => {
    const pool = [
      compared(2, 1),
      compared(3, 1),
      compared(1, 1),
      compared(9, 1),
      compared(4, 1, { status: "held" }),
      compared(5, 1, { status: "hidden" }),
      compared(6, 1, { game: "beta-saga" }),
      compared(7, 1, { player: "peanuts-native" }),
      compared(8, 1, { console: "3ds" }),
      compared(10, 1, { thorModel: "thor-lite" }),
    ];
    const { pairs } = holdCheck(compared(1, 5), pool, new Set([device(9)]), testRules);
    expect(pairs[0]?.medianLogRatio).toBeNull();
  });
});
