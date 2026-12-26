import type { PairObservation } from "@muninn/shared";
import type { DeviceKey, GpuGroupId, ScoringConfig } from "@muninn/shared";

const DAY_MS = 86_400_000;
/** A weight halves once per half-life. */
const HALVING = 0.5;
/** Cumulative weights this close to half count as exactly half. */
const HALF_TOLERANCE = 1e-12;

/** The middle value, or the mean of the middle two. */
export function median(values: readonly number[]): number {
  if (values.length === 0) {
    throw new Error("median of an empty list");
  }
  const sorted = [...values].sort((left, right) => left - right);
  const middle = Math.floor(sorted.length / 2);
  const upper = sorted[middle] ?? 0;
  return sorted.length % 2 === 1 ? upper : ((sorted[middle - 1] ?? 0) + upper) / 2;
}

/**
 * Sorted by value, the first value whose cumulative weight reaches half the total.
 * When it lands exactly on half, the mean of that value and the next.
 */
export function weightedMedian(items: readonly { value: number; weight: number }[]): number {
  if (items.length === 0) {
    throw new Error("weighted median of an empty list");
  }
  const sorted = [...items].sort((left, right) => left.value - right.value);
  const half = sorted.reduce((sum, item) => sum + item.weight, 0) / 2;
  let cumulative = 0;
  for (const [index, item] of sorted.entries()) {
    cumulative += item.weight;
    if (cumulative >= half - HALF_TOLERANCE * half) {
      const next = sorted[index + 1];
      const exactlyHalf = Math.abs(cumulative - half) <= HALF_TOLERANCE * half;
      return exactlyHalf && next !== undefined ? (item.value + next.value) / 2 : item.value;
    }
  }
  return sorted.at(-1)?.value ?? 0;
}

/** Recorded or typed weight, halved every halfLifeDays of age. */
export function sessionWeight(
  entry: "recorded" | "typed",
  submittedAt: Date,
  asOf: Date,
  config: ScoringConfig,
): number {
  const base = entry === "recorded" ? config.recordedWeight : config.typedWeight;
  const ageDays = Math.max(0, (asOf.getTime() - submittedAt.getTime()) / DAY_MS);
  return base * HALVING ** (ageDays / config.halfLifeDays);
}

interface ComboKey {
  readonly gpuGroup: GpuGroupId;
  readonly console: string;
  readonly player: string;
  readonly game: string;
}

export interface DeviceObservation extends ComboKey, PairObservation {
  readonly device: DeviceKey;
  readonly weight: number;
}

export interface PairMedian extends ComboKey, PairObservation {
  /** The sum of the device weights. */
  readonly weight: number;
  readonly devices: number;
  readonly deviceKeys: readonly DeviceKey[];
}

/**
 * For each combination and pair: each device's median log ratio and mean weight, then
 * the weighted median across devices, so every device gets one vote.
 */
export function aggregatePairs(observations: readonly DeviceObservation[]): PairMedian[] {
  const groups = new Map<
    string,
    { first: DeviceObservation; byDevice: Map<DeviceKey, DeviceObservation[]> }
  >();
  for (const observation of observations) {
    const key = JSON.stringify([
      observation.gpuGroup,
      observation.console,
      observation.player,
      observation.game,
      observation.a,
      observation.b,
    ]);
    const group = groups.get(key) ?? {
      first: observation,
      byDevice: new Map<DeviceKey, DeviceObservation[]>(),
    };
    group.byDevice.set(observation.device, [
      ...(group.byDevice.get(observation.device) ?? []),
      observation,
    ]);
    groups.set(key, group);
  }
  return [...groups.values()].map(({ first, byDevice }) => {
    const votes = [...byDevice.values()].map((deviceObservations) => ({
      value: median(deviceObservations.map((observation) => observation.logRatio)),
      weight:
        deviceObservations.reduce((sum, observation) => sum + observation.weight, 0) /
        deviceObservations.length,
    }));
    return {
      gpuGroup: first.gpuGroup,
      console: first.console,
      player: first.player,
      game: first.game,
      a: first.a,
      b: first.b,
      logRatio: weightedMedian(votes),
      weight: votes.reduce((sum, vote) => sum + vote.weight, 0),
      devices: votes.length,
      deviceKeys: [...byDevice.keys()],
    };
  });
}
