import { writeFileSync } from "node:fs";

import { defineConfig } from "astro/config";

import { loadSiteData } from "./src/lib/data.js";
import { redirectsFile } from "./src/lib/redirects.js";

// Static pages only, served by the muninn-thor Worker as static assets.
export default defineConfig({
  output: "static",
  site: "https://muninn-thor.theprismsystem965.workers.dev",
  trailingSlash: "always",
  build: { format: "directory" },
  integrations: [
    {
      name: "muninn-redirects",
      hooks: {
        "astro:build:done": ({ dir }) => {
          writeFileSync(new URL("_redirects", dir), redirectsFile(loadSiteData()));
        },
      },
    },
  ],
});
