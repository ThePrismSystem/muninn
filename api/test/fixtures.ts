import {
  deviceKey,
  registeredSchema,
  toRecord,
  type DeviceKey,
  type HeldPair,
  type SessionRecord,
  type SessionStatus,
  type Submission,
} from "@muninn/shared";
import { env } from "cloudflare:workers";

import type { App } from "../src/app.js";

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
export async function signBody(
  body: ArrayBuffer | Uint8Array<ArrayBuffer> | string,
  keys: TestKeyPair,
): Promise<string> {
  const bytes = typeof body === "string" ? new TextEncoder().encode(body) : body;
  const raw = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, keys.privateKey, bytes);
  return toBase64(rawToDer(new Uint8Array(raw)));
}

const DEVICE_KEY_HEX_LENGTH = 64;
const DEFAULT_FPS = 30;

const runBase = { startTempC: 38, endTempC: 41, glitches: "none" } as const;

const STOCK = { kind: "stock", version: "744.12" } as const;
const PURPLE = { kind: "custom", source: "purple-turnip", release: "v25.1.0" } as const;

type TypedSubmission = Extract<Submission, { entry: "typed" }>;

/** A typed session comparing stock with purple-turnip. */
export function typedSubmission(
  overrides: Partial<TypedSubmission> = {},
  fps: readonly [number, number] = [DEFAULT_FPS, DEFAULT_FPS],
): TypedSubmission {
  return {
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

/** What a session in an app the catalog lacks carries in place of a catalog player. */
export const VITA_NEXT = {
  player: "other",
  app: {
    package: "org.example.vita.next",
    name: "Vita Next",
    libraries: ["libhook_impl.so", "libmain_hook.so"],
  },
} satisfies Pick<Submission, "player" | "app">;

/** gzip, as the app compresses a session before signing it. */
export async function gzip(text: string): Promise<Uint8Array<ArrayBuffer>> {
  const stream = new Blob([text]).stream().pipeThrough(new CompressionStream("gzip"));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

const HEX = 16;
const ANDROID_ID_DIGITS = 16;

/** A fresh Android ID, so tests never share a device. */
export function newAndroidId(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(ANDROID_ID_DIGITS)), (byte) =>
    (byte % HEX).toString(HEX),
  ).join("");
}

/** A fresh /64 in IPv6's documentation range, as the prefix of an address. */
export function newBlock(): string {
  const groups = Array.from(crypto.getRandomValues(new Uint16Array(2)), (group) =>
    group.toString(HEX),
  );
  return `2001:db8:${groups.join(":")}`;
}

/** A fresh address, alone in its /64. */
export function newIp(): string {
  return `${newBlock()}::1`;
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

interface Device {
  readonly keys: TestKeyPair;
  readonly deviceKey: DeviceKey;
  readonly androidId: string;
  /** The address the device registered and uploads from. */
  readonly ip: string;
}

/** A PUT whose body is signed by keys, as the app uploads a session. */
async function signedPut(
  path: string,
  body: Uint8Array<ArrayBuffer>,
  keys: TestKeyPair,
  headers: Readonly<Record<string, string>> = {},
): Promise<Request> {
  return new Request(`${API}${path}`, {
    method: "PUT",
    body,
    headers: {
      "Content-Type": "application/gzip",
      "Muninn-Signature": await signBody(body, keys),
      ...headers,
    },
  });
}

interface Sent {
  readonly response: Response;
  readonly id: string;
  readonly bytes: Uint8Array<ArrayBuffer>;
}

export interface TestClient {
  readonly newDevice: (androidId?: string) => Promise<Device>;
  /** PUTs bytes to /v1/sessions/<id>, signed by the device's key unless keys are given. */
  readonly put: (
    device: Device,
    id: string,
    bytes: Uint8Array<ArrayBuffer>,
    keys?: TestKeyPair,
  ) => Promise<Response>;
  /** Gzips a session from the device, signed at the clock's time, and uploads it. */
  readonly send: (device: Device, session?: Submission) => Promise<Sent>;
}

/** Registers devices and uploads sessions through an app, signing at its clock's time. */
export function testClient(app: App, clock: () => Date): TestClient {
  async function newDevice(androidId = newAndroidId()): Promise<Device> {
    const keys = await newKeyPair();
    const ip = newIp();
    const body = registrationBody(keys, androidId, clock());
    const request = await signedPost("/v1/devices", body, keys, { "CF-Connecting-IP": ip });
    const { deviceKey } = registeredSchema.parse(await (await app.fetch(request, env)).json());
    return { keys, deviceKey, androidId, ip };
  }

  async function put(
    device: Device,
    id: string,
    bytes: Uint8Array<ArrayBuffer>,
    keys = device.keys,
  ): Promise<Response> {
    const request = await signedPut(`/v1/sessions/${id}`, bytes, keys, {
      "Muninn-Device": device.deviceKey,
      "CF-Connecting-IP": device.ip,
    });
    return app.fetch(request, env);
  }

  async function send(device: Device, session: Submission = typedSubmission()): Promise<Sent> {
    const signed = { ...session, deviceKey: device.deviceKey, signedAt: clock().toISOString() };
    const bytes = await gzip(JSON.stringify(signed));
    return { response: await put(device, session.id, bytes), id: session.id, bytes };
  }

  return { newDevice, put, send };
}

export interface StoredSession {
  readonly device: Device;
  /** The id of a session without a record; a record brings its own. */
  readonly id?: string;
  readonly status: SessionStatus;
  readonly submittedAt: Date;
  /** A typed session of the device's, stored as its record; null for none. */
  readonly record?: SessionRecord | null;
  readonly holdPairs?: readonly HeldPair[];
  readonly issues?: readonly { path: string; message: string }[];
  readonly rawBytes?: number;
}

/** Stores a session row directly, as the upload and the hourly check would leave it. */
export async function storeSession(stored: StoredSession): Promise<SessionRecord> {
  const record =
    stored.record === undefined
      ? toRecord(typedSubmission({ deviceKey: stored.device.deviceKey }))
      : stored.record;
  const id = record?.id ?? stored.id ?? crypto.randomUUID();
  await env.DB.prepare(
    `INSERT INTO sessions (id, device_key, submitted_at, status, raw_bytes, record, issues, hold_pairs)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
  )
    .bind(
      id,
      stored.device.deviceKey,
      stored.submittedAt.toISOString(),
      stored.status,
      stored.rawBytes ?? 1,
      record === null ? null : JSON.stringify(record),
      stored.issues === undefined ? null : JSON.stringify(stored.issues),
      stored.holdPairs === undefined ? null : JSON.stringify(stored.holdPairs),
    )
    .run();
  return record ?? toRecord(typedSubmission({ id, deviceKey: stored.device.deviceKey }));
}
