import { readFileSync } from "node:fs";
import path from "node:path";

import { CatalogError, type CatalogIssue, validateCatalog } from "./validate.js";

import type { Catalog } from "./schema.js";

const FILES = {
  consoles: "consoles.json",
  players: "players.json",
  driverSources: "driver-sources.json",
  thorModels: "thor-models.json",
} as const;

type ReadResult = { ok: true; value: unknown } | { ok: false; issue: CatalogIssue };

function readJson(dir: string, fileName: string): ReadResult {
  let text: string;
  try {
    text = readFileSync(path.join(dir, fileName), "utf8");
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    return { ok: false, issue: { path: fileName, message: `can't be read: ${reason}` } };
  }
  try {
    return { ok: true, value: JSON.parse(text) };
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    return { ok: false, issue: { path: fileName, message: `not valid JSON: ${reason}` } };
  }
}

/** Reads the catalog's JSON files from a folder and validates them together. */
export function loadCatalog(dir: string): Catalog {
  const raw: Record<string, unknown> = {};
  const issues: CatalogIssue[] = [];
  for (const [key, fileName] of Object.entries(FILES)) {
    const result = readJson(dir, fileName);
    if (result.ok) {
      raw[key] = result.value;
    } else {
      issues.push(result.issue);
    }
  }
  if (issues.length > 0) {
    throw new CatalogError(issues);
  }
  return validateCatalog(raw);
}
