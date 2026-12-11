import { cloudflareTest, readD1Migrations } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

// Resolved from this file, since knip loads the config from the repo root.
const migrations = await readD1Migrations(
  decodeURIComponent(new URL("migrations", import.meta.url).pathname),
);

export default defineConfig({
  plugins: [
    cloudflareTest({
      wrangler: { configPath: "./wrangler.jsonc" },
      miniflare: {
        bindings: {
          DEVICE_KEY_SECRET: "test-device-key-secret",
          IP_HASH_SECRET: "test-ip-hash-secret",
          EXPORT_TOKEN: "test-export-token",
          INTAKE_TOKEN: "test-intake-token",
          ADMIN_TOKEN: "test-admin-token",
          TEST_MIGRATIONS: migrations,
        },
      },
    }),
  ],
  test: {
    include: ["src/**/*.test.ts"],
    setupFiles: ["./test/setup.ts"],
    restoreMocks: true,
    coverage: {
      provider: "istanbul",
      include: ["src/**/*.ts"],
      exclude: ["**/*.test.ts"],
      reporter: ["text", "lcov", "html"],
      reportsDirectory: "./coverage",
      thresholds: { lines: 80, functions: 80, branches: 80, statements: 80 },
    },
  },
});
