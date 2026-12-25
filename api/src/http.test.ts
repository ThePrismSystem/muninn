import { describe, expect, test } from "vitest";

import { json } from "./http.js";

describe("json", () => {
  test("answers only in the shapes the shared schemas give", async () => {
    // @ts-expect-error: no answer has a sessionId field, so a renamed field fails to compile.
    const response = json({ sessionId: "x", status: "pending" });
    expect(response.headers.get("Content-Type")).toBe("application/json; charset=utf-8");
    expect(await response.json()).toEqual({ sessionId: "x", status: "pending" });
  });
});
