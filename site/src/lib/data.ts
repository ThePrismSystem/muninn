import { readFileSync } from "node:fs";
import path from "node:path";

import {
  datasetSchema,
  publishedCatalogSchema,
  type Dataset,
  type PublishedCatalog,
} from "@muninn/shared";

export interface SiteData {
  readonly dataset: Dataset;
  readonly catalog: PublishedCatalog;
  /** True for the fixture the site falls back to, which pages mark as sample data. */
  readonly sample: boolean;
}

/** The data a local build uses. Resolved from the working directory, since Astro bundles
 *  this module during a build and import.meta.url would point into the bundle. */
export const SAMPLE_DATA_DIR = path.resolve("fixtures/sample");

const loaded = new Map<string, SiteData>();

interface Schema<T> {
  safeParse(
    value: unknown,
  ): { success: true; data: T } | { success: false; error: { message: string } };
}

function readJson<T>(dir: string, name: string, schema: Schema<T>): T {
  const file = path.join(dir, name);
  let text: string;
  try {
    text = readFileSync(file, "utf8");
  } catch (error) {
    throw new Error(`Can't read ${file}`, { cause: error });
  }
  const result = schema.safeParse(JSON.parse(text));
  if (!result.success) {
    throw new Error(`${name} in ${dir} doesn't match its schema: ${result.error.message}`);
  }
  return result.data;
}

/** The dataset and catalog the site is built from: MUNINN_DATA_DIR, else the sample. */
export function loadSiteData(dir?: string): SiteData {
  const fromEnv = process.env.MUNINN_DATA_DIR;
  const resolved = path.resolve(
    dir ?? (fromEnv === undefined || fromEnv === "" ? SAMPLE_DATA_DIR : fromEnv),
  );
  const cached = loaded.get(resolved);
  if (cached !== undefined) {
    return cached;
  }
  const data: SiteData = {
    dataset: readJson(resolved, "dataset.json", datasetSchema),
    catalog: readJson(resolved, "catalog.json", publishedCatalogSchema),
    sample: resolved === SAMPLE_DATA_DIR,
  };
  loaded.set(resolved, data);
  return data;
}
