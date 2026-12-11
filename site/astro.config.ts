import { defineConfig } from "astro/config";

// Static pages only, served by the muninn-thor Worker as static assets.
export default defineConfig({
  output: "static",
  site: "https://muninn-thor.theprismsystem965.workers.dev",
  trailingSlash: "always",
  build: { format: "directory" },
});
