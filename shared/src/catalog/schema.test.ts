import { describe, expect, test } from "vitest";

import { releaseSchema } from "./schema.js";

describe("releaseSchema", () => {
  const release = {
    tag: "v25.1.0",
    name: "Turnip v25.1.0",
    publishedAt: "2026-11-01T00:00:00Z",
    prerelease: false,
    url: "https://github.com/example/releases/tag/v25.1.0",
  };

  test("takes only a tag a session's release could name", () => {
    expect(releaseSchema.safeParse(release).success).toBe(true);
    for (const tag of ["", "v1\u0007", "v1\u200b", "v".repeat(101)]) {
      expect(releaseSchema.safeParse({ ...release, tag }).success, JSON.stringify(tag)).toBe(false);
    }
  });

  test("takes only an https link", () => {
    for (const url of ["http://github.com/example", "javascript:alert(1)", "ftp://example.com/a"]) {
      expect(releaseSchema.safeParse({ ...release, url }).success, url).toBe(false);
    }
  });
});
