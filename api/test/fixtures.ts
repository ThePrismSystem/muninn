import { validateCatalog, type ScoringConfig } from "@muninn/shared";

import { workerBundle } from "../src/bundle.js";

const testConfig: ScoringConfig = {
  runScoreWeights: { average: 0.5, onePercentLow: 0.5 },
  recordedWeight: 1,
  typedWeight: 0.5,
  halfLifeDays: 90,
  minDevices: 3,
  glitchFlagDevices: 2,
  recommendMargin: 0.03,
  maintainerDevices: [],
};

const steps = { steps: ["Open Settings, then GPU driver."], writtenFor: "1.0" };

const testCatalog = validateCatalog({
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

export const testBundle = workerBundle(testCatalog, testConfig);
