import type { ApiErrorCode, Issue } from "@muninn/shared";

export const STATUS = {
  ok: 200,
  created: 201,
  badRequest: 400,
  unauthorized: 401,
  notFound: 404,
  methodNotAllowed: 405,
  conflict: 409,
  tooLarge: 413,
  unprocessable: 422,
  tooMany: 429,
} as const;

export function json(
  body: unknown,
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
    issues === undefined ? { error: code, message } : { error: code, message, issues },
    status,
  );
}
