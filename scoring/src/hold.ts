import {
  scoreRuns,
  sessionPairs,
  type HeldPair,
  type Session,
  type SessionRecord,
} from "@muninn/shared";

import { lookup, type RuleCatalog } from "./rules.js";

/** The spec holds a ratio more than 3 times, or under a third of, the median. */
const HOLD_FACTOR = 3;
const HOLD_LOG_RATIO = Math.log(HOLD_FACTOR);

function median(values: readonly number[]): number {
  const sorted = [...values].sort((left, right) => left - right);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1
    ? (sorted[middle] ?? 0)
    : ((sorted[middle - 1] ?? 0) + (sorted[middle] ?? 0)) / 2;
}

function pairKey(pair: { a: string; b: string }): string {
  return `${pair.a}\n${pair.b}`;
}

/**
 * Compares each driver pair in the session with the median of the other visible devices'
 * accepted ratios for the same GPU group, console, player and game, with one vote per
 * device. Holds the session when any pair is more than 3 times off its median.
 */
export function holdCheck(
  record: SessionRecord,
  pool: readonly Session[],
  hiddenDevices: ReadonlySet<string>,
  rules: RuleCatalog,
): { hold: boolean; pairs: HeldPair[] } {
  const group = lookup(rules.thorModels, record.thorModel);
  const ratiosByDevice = new Map<string, Map<string, number[]>>();
  for (const other of pool) {
    const comparable =
      other.status === "accepted" &&
      other.deviceKey !== record.deviceKey &&
      !hiddenDevices.has(other.deviceKey) &&
      lookup(rules.thorModels, other.thorModel) === group &&
      other.console === record.console &&
      other.player === record.player &&
      other.game === record.game;
    if (!comparable) {
      continue;
    }
    const ratios = ratiosByDevice.get(other.deviceKey) ?? new Map<string, number[]>();
    ratiosByDevice.set(other.deviceKey, ratios);
    for (const pair of sessionPairs(scoreRuns(other, rules.runScoreWeights))) {
      ratios.set(pairKey(pair), [...(ratios.get(pairKey(pair)) ?? []), pair.logRatio]);
    }
  }
  const pairs = sessionPairs(scoreRuns(record, rules.runScoreWeights)).map((pair) => {
    const deviceMedians = [...ratiosByDevice.values()].flatMap((ratios) => {
      const values = ratios.get(pairKey(pair));
      return values === undefined ? [] : [median(values)];
    });
    return {
      ...pair,
      medianLogRatio: deviceMedians.length < rules.minDevices ? null : median(deviceMedians),
    };
  });
  const hold = pairs.some(
    (pair) =>
      pair.medianLogRatio !== null &&
      Math.abs(pair.logRatio - pair.medianLogRatio) > HOLD_LOG_RATIO,
  );
  return { hold, pairs };
}
