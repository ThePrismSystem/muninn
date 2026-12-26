type Trend = "ahead" | "behind" | "even";

export interface Delta {
  readonly text: string;
  readonly trend: Trend;
}

const MINUS = "−";
/** Keeps a number and its unit on one line. */
export const NBSP = "\u00A0";
const PERCENT = 100;
/** "HH:MM" from an ISO timestamp. */
const TIME_START = "YYYY-MM-DDT".length;
const TIME_END = TIME_START + "HH:MM".length;

/** A lead over stock as signed text: +14.2%, −1.8% (a true minus), or 0.0% when even. */
export function formatDelta(percent: number, digits: 0 | 1): Delta {
  const scaled = percent * PERCENT;
  const fixed = Math.abs(scaled).toFixed(digits);
  if (Number(fixed) === 0) {
    return { text: `${(0).toFixed(digits)}%`, trend: "even" };
  }
  return scaled > 0
    ? { text: `+${fixed}%`, trend: "ahead" }
    : { text: `${MINUS}${fixed}%`, trend: "behind" };
}

/** A measured number, or n/a when it wasn't measured. */
export function formatNumber(value: number | null, digits: number): string {
  return value === null ? "n/a" : value.toFixed(digits);
}

/** A frame rate with its unit: "35.1 fps". */
export function fpsText(value: string): string {
  return `${value}${NBSP}fps`;
}

/** The UTC day, as "11 Dec 2026". */
export function formatDate(iso: string): string {
  const date = new Date(iso);
  const month = date.toLocaleString("en-US", { month: "short", timeZone: "UTC" });
  return `${String(date.getUTCDate())} ${month} ${String(date.getUTCFullYear())}`;
}

/** When the dataset was built, as "updated 11 Dec 2026, 03:07 UTC". */
export function formatUpdated(iso: string): string {
  const time = new Date(iso).toISOString().slice(TIME_START, TIME_END);
  return `updated ${formatDate(iso)}, ${time} UTC`;
}

/** A count and its noun, "6 devices", joined by a no-break space so a line never splits them. */
export function plural(count: number, word: string): string {
  return `${String(count)}${NBSP}${word}${count === 1 ? "" : "s"}`;
}

/** A fraction as a whole percent: 0.03 is 3%. */
export function percentText(fraction: number): string {
  return `${String(Math.round(fraction * PERCENT))}%`;
}
