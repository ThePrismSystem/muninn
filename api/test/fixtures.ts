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

export function toBase64(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes));
}

export interface TestKeyPair {
  readonly publicKey: string;
  readonly privateKey: CryptoKey;
}

/** A P-256 key pair, with the public key as base64 SPKI like Android's getEncoded(). */
export async function newKeyPair(): Promise<TestKeyPair> {
  const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, [
    "sign",
    "verify",
  ]);
  if (!("privateKey" in pair)) {
    throw new Error("ECDSA generateKey gave a single key");
  }
  const spki = await crypto.subtle.exportKey("spki", pair.publicKey);
  if (!(spki instanceof ArrayBuffer)) {
    throw new Error("SPKI export gave no bytes");
  }
  return { publicKey: toBase64(new Uint8Array(spki)), privateKey: pair.privateKey };
}

const COORDINATE_BYTES = 32;
const SIGN_BIT = 0x80;
const DER_SEQUENCE = 0x30;
const DER_INTEGER = 0x02;
/** A tag byte and a length byte for each of the two integers. */
const INTEGER_HEADERS = 4;

function derInteger(bytes: Uint8Array): number[] {
  let start = 0;
  while (start < bytes.length - 1 && bytes[start] === 0) {
    start += 1;
  }
  const trimmed = [...bytes.slice(start)];
  return (trimmed[0] ?? 0) >= SIGN_BIT ? [0x00, ...trimmed] : trimmed;
}

/** Encodes a raw r‖s signature as DER, the way Android's keystore signs. */
export function rawToDer(raw: Uint8Array): Uint8Array {
  const r = derInteger(raw.slice(0, COORDINATE_BYTES));
  const s = derInteger(raw.slice(COORDINATE_BYTES));
  return new Uint8Array([
    DER_SEQUENCE,
    INTEGER_HEADERS + r.length + s.length,
    DER_INTEGER,
    r.length,
    ...r,
    DER_INTEGER,
    s.length,
    ...s,
  ]);
}

/** Signs a body as the app does: ECDSA P-256 with SHA-256, DER, base64. */
export async function signBody(body: ArrayBuffer | string, keys: TestKeyPair): Promise<string> {
  const bytes = typeof body === "string" ? new TextEncoder().encode(body) : body;
  const raw = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, keys.privateKey, bytes);
  return toBase64(rawToDer(new Uint8Array(raw)));
}
