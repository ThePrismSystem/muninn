import { describe, expect, test } from "vitest";

import { devicePseudonym, publicSession } from "./public-session.js";
import { device, typedSession } from "./testing/fixtures.js";

import type { Session } from "@muninn/shared";

const runs = [
  { driver: "stock", fps: 40 },
  { driver: "purple-turnip@v1", fps: 44 },
];

function withStock(session: Session, version: string): Session {
  return {
    ...session,
    runs: session.runs.map((run) =>
      run.driver.kind === "stock" ? { ...run, driver: { kind: "stock", version } } : run,
    ),
  };
}

const tuned = {
  tuner: { app: "clustertune", profile: "Medium Underclock" },
  cpu: [{ firstCore: 0, maxKhz: 1_800_000, stockMaxKhz: 2_016_000 }],
  gpu: { maxHz: 600_000_000, stockMaxHz: 719_000_000 },
};

describe("publicSession", () => {
  test("keeps the text it recognizes and names the device by pseudonym", () => {
    const session = withStock(
      {
        ...typedSession({ device: device(1), runs }),
        fanSetting: "Custom",
        fanSpeedPercent: 55,
        clocks: tuned,
      },
      "V@0762.10",
    );
    const published = publicSession(session);
    expect(published).toMatchObject({
      id: session.id,
      device: devicePseudonym(device(1)),
      gpu: "Adreno (TM) 740",
      androidBuild: "AYN-Thor-13-20240101",
      playerVersion: "1.4.1",
      performanceMode: "Performance",
      fanSetting: "Custom",
      fanSpeedPercent: 55,
      clocks: tuned,
    });
    expect(published.runs[0]?.driver).toEqual({ kind: "stock", version: "V@0762.10" });
    expect(published.runs[1]?.driver).toEqual({
      kind: "custom",
      source: "purple-turnip",
      release: "v1",
    });
    expect(JSON.stringify(published)).not.toContain(device(1));
  });

  test("publishes null for any phone text it doesn't recognize", () => {
    const session = withStock(
      {
        ...typedSession({ device: device(1), runs }),
        gpu: "OpenGL ES 3.2 visit example.com",
        androidBuild: "my build, see example.com",
        playerVersion: "1.4.1 call me",
        performanceMode: "Turbo",
        fanSetting: "Loud",
        fanSpeedPercent: 55,
        clocks: { ...tuned, tuner: { app: "clustertune", profile: "My secret profile" } },
      },
      "OpenGL ES 3.2 V@0762.10 (GIT@abcdef)",
    );
    const published = publicSession(session);
    expect(published).toMatchObject({
      gpu: null,
      androidBuild: null,
      playerVersion: null,
      performanceMode: null,
      fanSetting: null,
      fanSpeedPercent: null,
      clocks: { ...tuned, tuner: { app: "clustertune", profile: null } },
    });
    expect(published.runs[0]?.driver).toEqual({ kind: "stock", version: null });
    const unread = { ...typedSession({ device: device(1), runs }), fanSetting: "Custom" };
    expect(publicSession(unread).fanSpeedPercent).toBeNull();
  });

  test("publishes only the fields it lists", () => {
    const session = { ...typedSession({ device: device(1), runs }), app: null };
    expect(Object.keys(publicSession(session)).sort()).toEqual([
      "androidBuild",
      "clocks",
      "console",
      "device",
      "entry",
      "fanSetting",
      "fanSpeedPercent",
      "game",
      "gpu",
      "id",
      "performanceMode",
      "player",
      "playerVersion",
      "renderer",
      "runs",
      "status",
      "submittedAt",
      "targetFps",
      "thorModel",
    ]);
  });
});
