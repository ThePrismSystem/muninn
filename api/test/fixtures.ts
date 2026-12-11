import {
  registeredSchema,
  validateCatalog,
  type ScoringConfig,
  type Submission,
} from "@muninn/shared";
import { env } from "cloudflare:workers";

import { workerBundle } from "../src/bundle.js";

import type { App } from "../src/app.js";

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
  deviceKey: "a".repeat(DEVICE_KEY_HEX_LENGTH),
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

const HEX = 16;
const ANDROID_ID_DIGITS = 16;

/** A fresh Android ID, so tests never share a device. */
export function newAndroidId(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(ANDROID_ID_DIGITS)), (byte) =>
    (byte % HEX).toString(HEX),
  ).join("");
}

const OCTET = 256;
const OCTETS = 4;

/** A fresh documentation-range IPv4 address. */
export function newIp(): string {
  const [a = 0, b = 0] = crypto.getRandomValues(new Uint8Array(2));
  return ["198", "18", String(a % OCTET), String(b % OCTET)].slice(0, OCTETS).join(".");
}

export const API = "https://api.test";

/** A POST whose body is signed by keys, as the app sends it. */
export async function signedPost(
  path: string,
  body: string,
  keys: TestKeyPair,
  headers: Readonly<Record<string, string>> = {},
): Promise<Request> {
  return new Request(`${API}${path}`, {
    method: "POST",
    body,
    headers: { "Muninn-Signature": await signBody(body, keys), ...headers },
  });
}

export function registrationBody(keys: TestKeyPair, androidId: string, signedAt: Date): string {
  return JSON.stringify({ androidId, publicKey: keys.publicKey, signedAt: signedAt.toISOString() });
}

export interface Device {
  readonly keys: TestKeyPair;
  readonly deviceKey: string;
  readonly androidId: string;
}

export interface TestClient {
  readonly newDevice: (androidId?: string) => Promise<Device>;
  readonly sessionRequest: (device: Device, body: string, keys?: TestKeyPair) => Promise<Request>;
  readonly submit: (device: Device, session: Submission) => Promise<Response>;
}

/** Registers devices and submits sessions through an app, signing at its clock's time. */
export function testClient(app: App, clock: () => Date): TestClient {
  async function newDevice(androidId = newAndroidId()): Promise<Device> {
    const keys = await newKeyPair();
    const body = registrationBody(keys, androidId, clock());
    const request = await signedPost("/v1/devices", body, keys, { "CF-Connecting-IP": newIp() });
    const { deviceKey } = registeredSchema.parse(await (await app.fetch(request, env)).json());
    return { keys, deviceKey, androidId };
  }

  function sessionRequest(device: Device, body: string, keys = device.keys): Promise<Request> {
    return signedPost("/v1/sessions", body, keys, { "Muninn-Device": device.deviceKey });
  }

  async function submit(device: Device, session: Submission): Promise<Response> {
    const body = JSON.stringify({
      ...session,
      deviceKey: device.deviceKey,
      signedAt: clock().toISOString(),
    });
    return app.fetch(await sessionRequest(device, body), env);
  }

  return { newDevice, sessionRequest, submit };
}

/** A typed session comparing stock with one release of purple-turnip, scored on averages. */
export function versus(stockFps: number, customFps: number, release: string): TypedSubmission {
  const session = typedSubmission({}, [stockFps, customFps]);
  const [stock, custom] = session.runs;
  if (stock === undefined || custom === undefined) {
    throw new Error("typedSubmission has two runs");
  }
  return {
    ...session,
    runs: [stock, { ...custom, driver: { kind: "custom", source: "purple-turnip", release } }],
  };
}
