/** One game on a driver's delta graph: its lead over stock, or null when not measured. */
export interface GraphPoint {
  readonly number: number;
  readonly percent: number | null;
  readonly best: boolean;
}

export interface GraphGeometry {
  readonly width: number;
  readonly height: number;
  readonly stockY: number;
  /** The plotting area inside the axis labels. */
  readonly plot: {
    readonly left: number;
    readonly right: number;
    readonly top: number;
    readonly bottom: number;
  };
  readonly gridlines: readonly { y: number; label: string }[];
  readonly ticks: readonly { x: number; label: string }[];
  readonly line: string;
  /** The line closed down to the stock line, for clipping green above and red below. */
  readonly area: string;
  readonly points: readonly { x: number; y: number; trend: "ahead" | "behind"; best: boolean }[];
}

/** Steps between gridlines, as fractions of stock: the finest that keeps the axis to a few lines. */
const STEP = { tenth: 0.1, fifth: 0.2, half: 0.5, one: 1, two: 2, five: 5, ten: 10 } as const;
const STEPS: readonly number[] = Object.values(STEP);
const MAX_INTERVALS = 5;
const PERCENT = 100;
/** Room for the axis labels around the plot. */
export const PAD = { top: 10, right: 12, bottom: 26, left: 52 } as const;
/** Coordinates are rounded to tenths of a pixel to keep the markup short. */
const PRECISION = 10;
const EPSILON = 1e-9;
/** Each game sits in the middle of its slot along the x axis. */
const SLOT_CENTER = 0.5;

function round(value: number): number {
  return Math.round(value * PRECISION) / PRECISION;
}

function gridLabel(value: number): string {
  if (value === 0) {
    return "stock";
  }
  const percent = String(Math.round(Math.abs(value) * PERCENT));
  return value > 0 ? `+${percent}%` : `−${percent}%`;
}

/** The whole steps above and below stock that hold every value, at the finest step that fits. */
function axis(values: readonly number[]): { step: number; top: number; bottom: number } {
  const most = Math.max(0, ...values);
  const least = Math.min(0, ...values);
  const span = (step: number) => ({
    step,
    top: Math.max(0, Math.ceil(most / step - EPSILON)),
    bottom: Math.min(0, Math.floor(least / step + EPSILON)),
  });
  const fits = STEPS.map(span).find(({ top, bottom }) => top - bottom <= MAX_INTERVALS);
  return fits ?? span(Math.max(...STEPS));
}

/** Lays out one driver's lead over stock, game by game, in a width by height box. */
export function deltaGraph(
  points: readonly GraphPoint[],
  size: { readonly width: number; readonly height: number },
): GraphGeometry {
  const measured = points.flatMap((point) => (point.percent === null ? [] : [point.percent]));
  const { step, top, bottom } = axis(measured);
  const high = top === bottom ? bottom + 1 : top;
  const plotWidth = size.width - PAD.left - PAD.right;
  const plotHeight = size.height - PAD.top - PAD.bottom;
  const y = (percent: number) =>
    round(PAD.top + ((high * step - percent) / ((high - bottom) * step)) * plotHeight);
  const x = (index: number) =>
    round(PAD.left + ((index + SLOT_CENTER) * plotWidth) / Math.max(points.length, 1));

  const gridlines = [];
  for (let line = high; line >= bottom; line -= 1) {
    gridlines.push({ y: y(line * step), label: gridLabel(line * step) });
  }
  const plotted = points.flatMap((point, index) =>
    point.percent === null
      ? []
      : [
          {
            x: x(index),
            y: y(point.percent),
            trend: point.percent < 0 ? ("behind" as const) : ("ahead" as const),
            best: point.best,
          },
        ],
  );
  const stockY = y(0);
  const line = plotted
    .map((point, index) => `${index === 0 ? "M" : "L"}${String(point.x)} ${String(point.y)}`)
    .join(" ");
  const first = plotted[0];
  const last = plotted.at(-1);
  const area =
    first === undefined || last === undefined
      ? ""
      : `M${String(first.x)} ${String(stockY)} ${line.replace(/^M/, "L")} L${String(last.x)} ${String(stockY)} Z`;
  return {
    width: size.width,
    height: size.height,
    stockY,
    plot: {
      left: PAD.left,
      right: size.width - PAD.right,
      top: PAD.top,
      bottom: size.height - PAD.bottom,
    },
    gridlines,
    ticks: points.map((point, index) => ({ x: x(index), label: String(point.number) })),
    line,
    area,
    points: plotted,
  };
}
