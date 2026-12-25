import { sameToken } from "./crypto.js";

import type { ApiAnswer, ApiErrorCode, Issue } from "@muninn/shared";
import type { z } from "zod";

export const STATUS = {
  ok: 200,
  created: 201,
  accepted: 202,
  badRequest: 400,
  unauthorized: 401,
  notFound: 404,
  methodNotAllowed: 405,
  conflict: 409,
  tooLarge: 413,
  tooMany: 429,
  internal: 500,
  unavailable: 503,
} as const;

/** A JSON answer, in one of the shapes the shared schemas give. */
export function json(
  body: ApiAnswer,
  status: number = STATUS.ok,
  headers: Readonly<Record<string, string>> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...headers },
  });
}

export function apiError(
  code: ApiErrorCode,
  message: string,
  status: number,
  issues?: readonly Issue[],
): Response {
  return json(
    issues === undefined ? { error: code, message } : { error: code, message, issues: [...issues] },
    status,
  );
}

/** The header carrying the base64 DER signature of the raw body. */
export const SIGNATURE_HEADER = "Muninn-Signature";

const MINUTE_MS = 60_000;
/** How far a signature's signedAt may be from the server's clock. */
const SIGNATURE_WINDOW_MINUTES = 10;

export interface Body {
  readonly bytes: ArrayBuffer;
  readonly text: string;
}

function tooLarge(limit: number): Response {
  return apiError("too_large", `The body is over ${String(limit)} bytes.`, STATUS.tooLarge);
}

/** The raw body, read until it passes limit (a 413) and no further. */
export async function readBytes(request: Request, limit: number): Promise<ArrayBuffer | Response> {
  if (Number(request.headers.get("Content-Length") ?? 0) > limit) {
    return tooLarge(limit);
  }
  const chunks: Uint8Array[] = [];
  let size = 0;
  const reader = request.body?.getReader();
  for (;;) {
    const chunk = await reader?.read();
    if (chunk === undefined || chunk.done) {
      break;
    }
    const value: unknown = chunk.value;
    if (!(value instanceof Uint8Array)) {
      throw new TypeError("A request body chunk wasn't bytes");
    }
    size += value.byteLength;
    if (size > limit) {
      await reader?.cancel();
      return tooLarge(limit);
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return bytes.buffer;
}

/** The raw body as UTF-8 text, or a 413 when it's over limit. */
export async function readBody(request: Request, limit: number): Promise<Body | Response> {
  const bytes = await readBytes(request, limit);
  if (bytes instanceof Response) {
    return bytes;
  }
  try {
    // Fatal and keeping any BOM, so the text stored is exactly the bytes that were signed.
    const decoder = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });
    return { bytes, text: decoder.decode(bytes) };
  } catch {
    return apiError("invalid_json", "The body isn't UTF-8.", STATUS.badRequest);
  }
}

/** The body parsed with schema, or a 400 naming what's wrong. */
export function parseBody<T extends object>(text: string, schema: z.ZodType<T>): T | Response {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return apiError("invalid_json", "The body isn't JSON.", STATUS.badRequest);
  }
  const result = schema.safeParse(value);
  if (result.success) {
    return result.data;
  }
  const issues = result.error.issues.map((issue) => ({
    path: issue.path.map(String).join("."),
    message: issue.message,
  }));
  return apiError(
    "invalid_body",
    "The body doesn't match the API's schema.",
    STATUS.badRequest,
    issues,
  );
}

/** A 401 when signedAt is more than 10 minutes from now, which usually means a wrong clock. */
export function staleSignature(signedAt: string, now: Date): Response | null {
  const offset = Math.abs(now.getTime() - Date.parse(signedAt));
  return offset > SIGNATURE_WINDOW_MINUTES * MINUTE_MS
    ? apiError(
        "stale_signature",
        `The signature is from ${signedAt}, more than ${String(SIGNATURE_WINDOW_MINUTES)} minutes from the server's time. Check the device clock, then sign again.`,
        STATUS.unauthorized,
      )
    : null;
}

const BEARER = "Bearer ";

/** A 401 unless the request carries expected as its bearer token. */
export function unauthorized(request: Request, expected: string): Response | null {
  const header = request.headers.get("Authorization");
  const token = header?.startsWith(BEARER) === true ? header.slice(BEARER.length) : null;
  return sameToken(token, expected)
    ? null
    : apiError("unauthorized", "This endpoint needs its bearer token.", STATUS.unauthorized);
}
