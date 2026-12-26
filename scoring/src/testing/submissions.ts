import { deviceKey, validateCatalog, type Submission } from "@muninn/shared";

import { ruleCatalog } from "../rules.js";

import { testConfig } from "./fixtures.js";

/** Players for each rule: a Vulkan emulator per console, one without Vulkan, one that
 *  can't load custom drivers, and a native port. */
const steps = { steps: ["Open Settings, then GPU driver."], writtenFor: "1.0" };

const ruleTestCatalog = validateCatalog({
  consoles: [
    { id: "switch", name: "Nintendo Switch" },
    { id: "3ds", name: "Nintendo 3DS" },
  ],
  players: [
    {
      id: "eden-duo",
      name: "Eden Duo",
      kind: "emulator",
      consoles: ["switch"],
      packages: ["dev.eden.duo"],
      renderers: ["vulkan"],
      customDrivers: steps,
    },
    {
      id: "azahar",
      name: "Azahar",
      kind: "emulator",
      consoles: ["3ds"],
      packages: ["io.github.lime3ds.android"],
      renderers: ["vulkan", "opengl"],
      customDrivers: steps,
    },
    {
      id: "gl-only",
      name: "GL Only",
      kind: "emulator",
      consoles: ["3ds"],
      packages: ["test.gl.only"],
      renderers: ["opengl"],
      customDrivers: null,
    },
    {
      id: "stock-only",
      name: "Stock Only",
      kind: "emulator",
      consoles: ["3ds"],
      packages: ["test.stock.only"],
      renderers: ["vulkan"],
      customDrivers: null,
    },
    {
      id: "peanuts-native",
      name: "Peanuts Native",
      kind: "native-port",
      consoles: ["switch"],
      packages: ["test.peanuts"],
      renderers: ["vulkan"],
      customDrivers: steps,
    },
  ],
  driverSources: [
    {
      id: "purple-turnip",
      name: "Mr. Purple Turnip",
      repository: "MrPurple666/purple-turnip",
      gpuFamilies: ["adreno-6xx", "adreno-7xx", "adreno-8xx"],
    },
    {
      id: "k11mch1",
      name: "K11MCH1",
      repository: "K11MCH1/AdrenoToolsDrivers",
      gpuFamilies: ["adreno-7xx"],
    },
  ],
  thorModels: [
    {
      id: "thor-pro",
      name: "Thor Pro",
      soc: "Snapdragon 8 Gen 2",
      gpu: "Adreno 740",
      gpuGroup: "adreno-740",
      ramGb: 12,
    },
    {
      id: "thor-lite",
      name: "Thor Lite",
      soc: "Snapdragon 865",
      gpu: "Adreno 650",
      gpuGroup: "adreno-650",
      ramGb: 8,
    },
  ],
  games: {
    switch: { source: "test", games: [{ id: "alpha-quest", title: "Alpha Quest" }] },
    "3ds": { source: "test", games: [{ id: "beta-saga", title: "Beta Saga" }] },
  },
});

export const testRules = ruleCatalog(ruleTestCatalog, testConfig, {
  "purple-turnip": [{ tag: "v1" }, { tag: "v25.1.0" }],
  k11mch1: [{ tag: "v26.1.0" }],
});

export type RecordedSubmission = Extract<Submission, { entry: "recorded" }>;
export type TypedSubmission = Extract<Submission, { entry: "typed" }>;

const NS_PER_SECOND = 1e9;
const CAPTURE_SECONDS = 60;

/** Present times for a steady frame rate, in nanoseconds from the start of the capture. */
export function frameTimes(fps: number, from = 0, to = CAPTURE_SECONDS): number[] {
  const interval = NS_PER_SECOND / fps;
  const count = Math.floor(((to - from) * NS_PER_SECOND) / interval);
  return Array.from({ length: count + 1 }, (_unused, index) =>
    Math.round(from * NS_PER_SECOND + index * interval),
  );
}

const DEVICE_KEY_HEX_LENGTH = 64;
/** Low, so recorded fixtures stay small. */
const DEFAULT_FPS = 30;

const runBase = { startTempC: 38, endTempC: 41, glitches: "none" } as const;
const sessionBase = {
  deviceKey: deviceKey.parse("a".repeat(DEVICE_KEY_HEX_LENGTH)),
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
} as const;

/** What a session in an app the catalog lacks carries in place of a catalog player. */
export const VITA_NEXT = {
  player: "other",
  app: {
    package: "org.example.vita.next",
    name: "Vita Next",
    libraries: ["libhook_impl.so", "libmain_hook.so"],
  },
} satisfies Pick<Submission, "player" | "app">;

export const STOCK = { kind: "stock", version: "744.12" } as const;
export const PURPLE = { kind: "custom", source: "purple-turnip", release: "v25.1.0" } as const;

export function recordedSubmission(
  overrides: Partial<RecordedSubmission> = {},
  fps: readonly [number, number] = [DEFAULT_FPS, DEFAULT_FPS],
): RecordedSubmission {
  return {
    ...sessionBase,
    id: crypto.randomUUID(),
    signedAt: new Date().toISOString(),
    entry: "recorded",
    runs: [
      { ...runBase, order: 0, driver: STOCK, frameTimesNs: frameTimes(fps[0]) },
      { ...runBase, order: 1, driver: PURPLE, frameTimesNs: frameTimes(fps[1]) },
    ],
    ...overrides,
  };
}

export function typedSubmission(
  overrides: Partial<TypedSubmission> = {},
  fps: readonly [number, number] = [DEFAULT_FPS, DEFAULT_FPS],
): TypedSubmission {
  return {
    ...sessionBase,
    id: crypto.randomUUID(),
    signedAt: new Date().toISOString(),
    entry: "typed",
    runs: [
      { ...runBase, order: 0, driver: STOCK, averageFps: fps[0], onePercentLowFps: null },
      { ...runBase, order: 1, driver: PURPLE, averageFps: fps[1], onePercentLowFps: null },
    ],
    ...overrides,
  };
}
