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

/** A player's version when it reads as one: "1.4.1", "v0.0.4-rc3" or "2512-123". */
export const publishedVersion = z
  .string()
  .max(MAX_VERSION_LENGTH)
  .regex(/^v?\d+(?:[.\-+_][0-9A-Za-z]+)*$/);
