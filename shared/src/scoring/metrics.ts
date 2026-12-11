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
  const intervals: number[] = [];
  let previous: number | undefined;
  for (const time of frameTimesNs) {
    if (previous !== undefined && time > previous) {
      intervals.push(time - previous);
    }
    previous = time;
  }
  if (intervals.length === 0) {
    return null;
  }
  const spanNs = intervals.reduce((sum, gap) => sum + gap, 0);
  const durationS = spanNs / NS_PER_SECOND;

  const slowestFirst = [...intervals].sort((a, b) => b - a);
  let covered = 0;
  let lowInterval = 0;
  for (const gap of slowestFirst) {
    covered += gap;
    lowInterval = gap;
    if (covered * PERCENT >= spanNs * LOW_PERCENT) {
      break;
    }
  }

  return {
    averageFps: intervals.length / durationS,
    onePercentLowFps: NS_PER_SECOND / lowInterval,
    stutters: intervals.filter((gap) => gap * targetFps > STUTTER_FACTOR * NS_PER_SECOND).length,
    durationS,
  };
}
