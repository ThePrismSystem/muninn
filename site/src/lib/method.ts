import { percentText } from "./format.js";

import type { Dataset } from "@muninn/shared";

type ScoringConfig = Dataset["config"];

const HALF = 0.5;

/**
 * The method page's sentences about weights. Scoring only ever compares the weights with each
 * other, so each is shown as a share: typed runs against recorded ones, and the average and the
 * 1% low against their sum.
 */
export function weightText(config: ScoringConfig): { typed: string; blend: string } {
  const typed = config.typedWeight / config.recordedWeight;
  const { average, onePercentLow } = config.runScoreWeights;
  const total = average + onePercentLow;
  return {
    typed: typed === HALF ? "half as much as" : `${percentText(typed)} as much as`,
    blend:
      average === onePercentLow
        ? "with equal weight"
        : `weighting the average ${percentText(average / total)} and the 1% low ${percentText(onePercentLow / total)}`,
  };
}
