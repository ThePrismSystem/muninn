import { z } from "zod";

/** Lowercase letters and digits joined by single hyphens. */
export const slug = z
  .string()
  .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, "must be lowercase letters and digits joined by hyphens");

export const text = z.string().min(1);

/** A device key: the keyed hash the Worker stores in place of the Android ID. */
export const deviceKey = z.string().regex(/^[0-9a-f]{64}$/, "must be 64 lowercase hex characters");
