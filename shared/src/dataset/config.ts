import { z } from "zod";

import { devicePseudonym } from "../fields.js";

/** The scoring settings. Published inside the dataset so anyone can redo the numbers. */
export const scoringConfigSchema = z.strictObject({
  runScoreWeights: z.strictObject({
    average: z.number().positive(),
    onePercentLow: z.number().positive(),
  }),
  recordedWeight: z.number().positive(),
  typedWeight: z.number().positive(),
  halfLifeDays: z.number().positive(),
  minDevices: z.int().min(1),
  glitchFlagDevices: z.int().min(1),
  recommendMargin: z.number().nonnegative(),
  /** The maintainer's devices by pseudonym, as the dataset names them; this file is public. */
  maintainerDevices: z.array(devicePseudonym),
});
export type ScoringConfig = z.infer<typeof scoringConfigSchema>;
