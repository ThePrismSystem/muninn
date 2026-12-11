// Writes src/generated/bundle.json: the catalog and scoring settings the Worker
// checks sessions against, so a request never has to load them.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";

import { scoringConfigSchema } from "@muninn/shared";
import { loadCatalog } from "@muninn/shared/node";

import { workerBundle } from "../src/bundle.js";

const root = path.resolve(import.meta.dirname, "../..");
const out = path.resolve(import.meta.dirname, "../src/generated/bundle.json");

const catalog = loadCatalog(path.join(root, "catalog"));
const config = scoringConfigSchema.parse(
  JSON.parse(readFileSync(path.join(root, "scoring/config.json"), "utf8")),
);
mkdirSync(path.dirname(out), { recursive: true });
writeFileSync(out, JSON.stringify(workerBundle(catalog, config)));
