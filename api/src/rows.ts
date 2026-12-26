import { z } from "zod";

/** The columns every session row has. */
const base = { id: z.string(), device_key: z.string() };
const record = z.string();
const issues = z.string();
/** The player a row's record names, from json_extract. */
const player = z.string().nullable();

/**
 * A session row, by status: a pending row has nothing checked yet, an accepted or held one
 * has its record, a refused one its issues, and a hidden one whatever it had when hidden.
 * Each row is parsed once, so a row whose columns don't fit its status stops the request.
 */
const storedSessionSchema = z.discriminatedUnion("status", [
  z.object({ ...base, status: z.literal("pending"), record: z.null(), issues: z.null(), player }),
  z.object({ ...base, status: z.literal("accepted"), record, issues: z.null(), player }),
  z.object({ ...base, status: z.literal("held"), record, issues: z.null(), player }),
  z.object({ ...base, status: z.literal("refused"), record: z.null(), issues, player }),
  z.object({
    ...base,
    status: z.literal("hidden"),
    record: record.nullable(),
    issues: issues.nullable(),
    player,
  }),
]);
export type StoredSession = z.infer<typeof storedSessionSchema>;

/** The session with this id, or null when there's none. */
export async function storedSession(db: D1Database, id: string): Promise<StoredSession | null> {
  const row = await db
    .prepare(
      `SELECT id, device_key, status, record, issues, json_extract(record, '$.player') AS player
       FROM sessions WHERE id = ?`,
    )
    .bind(id)
    .first();
  return row === null ? null : storedSessionSchema.parse(row);
}
