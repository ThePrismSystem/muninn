import { describe, expect, test } from "vitest";

import {
  receivedSchema,
  apiErrorSchema,
  exportPageSchema,
  heldSessionSchema,
  hiddenDevicesSchema,
  registeredSchema,
  registrationSchema,
} from "./schema.js";

const session = {
  id: "0b6f3f2e-4f7a-4c5e-9a39-0f2b8e1d7c11",
  deviceKey: "a".repeat(64),
  signedAt: "2026-12-01T09:59:58Z",
  submittedAt: "2026-12-01T10:00:00Z",
  status: "held",
  entry: "typed",
  thorModel: "thor-pro",
  gpu: "Adreno (TM) 740",
  androidBuild: "AYN-Thor-13-20240101",
  console: "switch",
  player: "eden-duo",
  playerVersion: "1.4.1",
  renderer: "vulkan",
  game: "alpha-quest",
  targetFps: 60,
  performanceMode: "performance",
  fanSetting: "auto",
  runs: [
    {
      driver: { kind: "stock", version: "744.12" },
      order: 0,
      startTempC: 38,
      endTempC: 41,
      glitches: "none",
      averageFps: 48,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    },
    {
      driver: { kind: "custom", source: "purple-turnip", release: "v25.1.0" },
      order: 1,
      startTempC: 39,
      endTempC: 42,
      glitches: "minor",
      averageFps: 55,
      onePercentLowFps: 40,
      stuttersPerMinute: null,
    },
  ],
};

const registration = {
  androidId: "9f86d081884c7d65",
  publicKey: `${"A".repeat(122)}==`,
  signedAt: "2026-12-01T09:59:58Z",
};

describe("registrationSchema", () => {
  test("accepts an Android ID of up to 16 lowercase hex characters", () => {
    expect(registrationSchema.safeParse(registration).success).toBe(true);
    expect(registrationSchema.safeParse({ ...registration, androidId: "a1b2" }).success).toBe(true);
  });

  test.each([
    ["an uppercase Android ID", { ...registration, androidId: "9F86D081884C7D65" }],
    ["a 17-character Android ID", { ...registration, androidId: "9f86d081884c7d650" }],
    ["a public key that isn't base64", { ...registration, publicKey: "not base64!" }],
    ["a public key over 200 characters", { ...registration, publicKey: "A".repeat(204) }],
    ["an extra field", { ...registration, deviceKey: "a".repeat(64) }],
  ])("rejects %s", (_name, body) => {
    expect(registrationSchema.safeParse(body).success).toBe(false);
  });
});

describe("responses", () => {
  test("a registration answers with the device key", () => {
    expect(registeredSchema.safeParse({ deviceKey: "a".repeat(64) }).success).toBe(true);
  });

  test("a submission answers with any stored status, hidden included", () => {
    for (const status of ["accepted", "held", "hidden"]) {
      expect(receivedSchema.safeParse({ id: session.id, status }).success).toBe(true);
    }
  });

  test("an error carries a known code and its issues", () => {
    const error = {
      error: "invalid_body",
      message: "The session breaks 1 rule.",
      issues: [{ path: "runs.1.averageFps", message: "is above 120 FPS" }],
    };
    expect(apiErrorSchema.safeParse(error).success).toBe(true);
    expect(apiErrorSchema.safeParse({ ...error, error: "teapot" }).success).toBe(false);
  });

  test("an export page round-trips its sessions", () => {
    const page = { sessions: [session], next: null };
    expect(exportPageSchema.parse(JSON.parse(JSON.stringify(page)))).toEqual(page);
    expect(exportPageSchema.safeParse({ sessions: [], next: session.id }).success).toBe(true);
  });

  test("hidden devices are device keys", () => {
    expect(hiddenDevicesSchema.safeParse({ hiddenDevices: ["b".repeat(64)] }).success).toBe(true);
    expect(hiddenDevicesSchema.safeParse({ hiddenDevices: ["b".repeat(16)] }).success).toBe(false);
  });

  test("a held session names its device by pseudonym and shows each pair against its median", () => {
    const held = {
      id: session.id,
      device: "0123456789abcdef",
      submittedAt: session.submittedAt,
      console: "switch",
      player: "eden-duo",
      app: null,
      game: "alpha-quest",
      pairs: [{ a: "purple-turnip@v25.1.0", b: "stock", logRatio: 1.4, medianLogRatio: 0.18 }],
    };
    expect(heldSessionSchema.safeParse(held).success).toBe(true);
    expect(heldSessionSchema.safeParse({ ...held, device: "a".repeat(64) }).success).toBe(false);
  });
});
