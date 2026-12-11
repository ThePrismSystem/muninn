import { env } from "cloudflare:workers";
import { afterEach, describe, expect, test } from "vitest";

import { R2_FREE_TIER, releaseBytes, reserveBytes, reserveOperation } from "./budget.js";

const NOW = new Date("2026-12-10T12:00:00Z");
const DAY_MS = 86_400_000;
/** R2_BUDGET_PERCENT is 80 in wrangler.jsonc. */
const SHARE = 0.8;
const CLASS_A_LIMIT = R2_FREE_TIER.classA * SHARE;
const STORAGE_LIMIT = R2_FREE_TIER.storageBytes * SHARE;

afterEach(async () => {
  await env.DB.prepare("DELETE FROM r2_budget").run();
});

async function setUsed(kind: string, day: string, used: number): Promise<void> {
  await env.DB.prepare("INSERT INTO r2_budget (kind, day, used) VALUES (?, ?, ?)")
    .bind(kind, day, used)
    .run();
}

async function storageUsed(): Promise<number> {
  const row = await env.DB.prepare(
    "SELECT used FROM r2_budget WHERE kind = 'storage' AND day = ''",
  ).first<{ used: number }>();
  return row?.used ?? 0;
}

describe("reserveOperation", () => {
  test("reserves operations up to the budget, then refuses", async () => {
    await setUsed("class-a", "2026-12-10", CLASS_A_LIMIT - 1);
    expect(await reserveOperation(env, "class-a", NOW)).toBe(true);
    expect(await reserveOperation(env, "class-a", NOW)).toBe(false);
  });

  test("counts the last 31 days, whatever the calendar month", async () => {
    await setUsed("class-a", "2026-11-10", CLASS_A_LIMIT);
    expect(await reserveOperation(env, "class-a", NOW)).toBe(false);
    expect(await reserveOperation(env, "class-a", new Date(NOW.getTime() + DAY_MS))).toBe(true);
  });

  test("counts Class A and Class B apart", async () => {
    await setUsed("class-a", "2026-12-10", CLASS_A_LIMIT);
    expect(await reserveOperation(env, "class-b", NOW)).toBe(true);
  });
});

describe("reserveBytes", () => {
  test("reserves bytes up to the storage budget and frees them again, never below 0", async () => {
    expect(await reserveBytes(env, STORAGE_LIMIT)).toBe(true);
    expect(await reserveBytes(env, 1)).toBe(false);
    await releaseBytes(env, 10);
    expect(await reserveBytes(env, 10)).toBe(true);
    await releaseBytes(env, STORAGE_LIMIT * 2);
    expect(await storageUsed()).toBe(0);
  });
});

test.each(["0", "101", "12.5", "", "eighty"])(
  "refuses everything when R2_BUDGET_PERCENT is %j",
  async (percent) => {
    const odd = { DB: env.DB, R2_BUDGET_PERCENT: percent };
    expect(await reserveOperation(odd, "class-b", NOW)).toBe(false);
    expect(await reserveBytes(odd, 1)).toBe(false);
  },
);
