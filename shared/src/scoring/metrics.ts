const NS_PER_SECOND = 1e9;
const LOW_PERCENT = 1;
const PERCENT = 100;
const STUTTER_FACTOR = 2;

export interface RecordedMetrics {
  readonly averageFps: number;
  readonly onePercentLowFps: number;
  readonly stutters: number;
  readonly durationS: number;
}

/**
 * Turns a capture's frame present times (nanoseconds from the start) into its metrics.
 * The 1% low is weighted by time: it's the frame rate that the slowest 1% of the
 * capture's time ran at, which equals slicing the capture into fixed time slices and
 * taking the 1st percentile. Repeated timestamps count as one frame. Null when there
 * are fewer than two distinct frame times.
 */
export function recordedMetrics(
  frameTimesNs: readonly number[],
  targetFps: number,
): RecordedMetrics | null {
  // A typed array sorts numerically in native code, far faster than a comparator.
  const intervals = new Float64Array(Math.max(frameTimesNs.length - 1, 0));
  let count = 0;
  let spanNs = 0;
  let stutters = 0;
  let previous: number | undefined;
  for (const time of frameTimesNs) {
    if (previous !== undefined && time > previous) {
      const gap = time - previous;
      intervals[count] = gap;
      count += 1;
      spanNs += gap;
      if (gap * targetFps > STUTTER_FACTOR * NS_PER_SECOND) {
        stutters += 1;
      }
    }
    previous = time;
  }
  if (count === 0) {
    return null;
  }
  const durationS = spanNs / NS_PER_SECOND;

  const ascending = intervals.subarray(0, count).sort();
  let covered = 0;
  let lowInterval = 0;
  for (let index = count - 1; index >= 0; index -= 1) {
    lowInterval = ascending[index] ?? 0;
    covered += lowInterval;
    if (covered * PERCENT >= spanNs * LOW_PERCENT) {
      break;
    }
  }

  return {
    averageFps: count / durationS,
    onePercentLowFps: NS_PER_SECOND / lowInterval,
    stutters,
    durationS,
  };
}
