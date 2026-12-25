import { z } from "zod";

// Phones send these as free text. Pages show only what matches here.

/** AYN's performance modes, as its menu names them. */
export const PERFORMANCE_MODES = ["Standard", "Performance", "High performance"] as const;

export const FAN_SETTINGS = ["Quiet", "Smart", "Sport", "Custom"] as const;
export const CUSTOM_FAN = "Custom";

/** ClusterTune's built-in profiles, and "Custom" for one the owner made. */
export const TUNER_PROFILES = [
  "Stock",
  "Small Underclock",
  "Medium Underclock",
  "Large Underclock",
  "Custom",
] as const;

const MAX_VERSION_LENGTH = 32;

/** A player's version when it reads as one: "1.4.1", "v0.0.4-rc3" or "0.6.7+f394f5d94". After the
 *  first number come only numbers, commit ids and release names, since a phone could send any
 *  text and the version is published. */
export const publishedVersion = z
  .string()
  .max(MAX_VERSION_LENGTH)
  .regex(
    /^v?\d+(?:[.\-+_](?:\d+|[0-9a-f]{7,}|(?:alpha|beta|canary|dev|nightly|pre|preview|rc)\d*))*$/i,
  );

const MAX_BUILD_LENGTH = 64;

/** The GPU as Adreno's GL_RENDERER names it, such as "Adreno (TM) 740". */
export const publishedGpu = z.string().regex(/^Adreno \(TM\) \d{3,4}$/);

/** Android's build id as Build.DISPLAY gives one: letters, digits, dots, dashes and underscores. */
export const publishedBuild = z
  .string()
  .max(MAX_BUILD_LENGTH)
  .regex(/^[A-Za-z0-9][A-Za-z0-9._-]*$/);

/** The stock driver's build from GL_VERSION, such as "V@0762.10". */
export const publishedStockVersion = z.string().regex(/^(?:V@)?\d{1,5}(?:\.\d{1,5}){0,3}$/);
