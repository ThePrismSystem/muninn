# Muninn API intake Implementation Plan (Plan 3b)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development
> (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps
> use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move session checks out of the Worker into an hourly job, keep raw sessions
compressed in a private R2 bucket under a free-tier budget, and keep only per-run metrics
in D1.

**Architecture:** The app gzips and signs each session. The Worker checks the signature,
the device and the daily limit, reserves R2 budget, stores the bytes unread at
`sessions/<id>.json.gz` and a pending row in D1. `score intake`, run hourly by a GitHub
Action, reads pending sessions through token-protected endpoints, runs every Validation
rule and the hold check in Node, and posts each result back: a metrics-only record, or
the issues that refused it. The nightly job exports the records, scores them and deploys
the dataset to Pages.

**Tech Stack:** As Plan 3. `node:zlib` in scoring; `CompressionStream` in Worker tests. No
new dependencies.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md`: What a run stores,
Validation, Scoring (opening), Architecture (Data flow, Raw data, R2 budget). Builds on
Plan 3 (`2026-12-10-muninn-api.md`, Tasks 1 to 10 done on `feat/api`); Task 8 here
replaces Plan 3's Task 11.

Not in this plan: the one-time raw download links (the spec decides them with the site)
and the script that recomputes stored metrics (written when step 1 of Scoring changes).

## Global Constraints

- The Worker never parses or inflates a session body, so a session request stays far
  under the free plan's 10 ms of CPU.
- R2 free tier: 10 GB-month of storage, 1,000,000 Class A and 10,000,000 Class B
  operations a month; deletes are free. `R2_BUDGET_PERCENT` is 80 in production and 10
  in staging. Storage counts the bytes stored now (R2 bills the average daily peak);
  operation counts reset each UTC month. Over budget: 503 `over_budget`, and R2 is not
  called. Only the Worker touches R2.
- `MAX_UPLOAD_BYTES` 1,000,000 (gzip; 12 runs at 120 FPS measure 0.47 MB).
  `MAX_BODY_BYTES` 1,500,000 unpacked. `MAX_RUNS` 12. 20 sessions per device in a
  rolling 24 hours, counted on arrival, refused ones included. `signedAt` within 10
  minutes of arrival. Hold when a pair is more than ln 3 off the median of at least
  `minDevices` (3) other visible devices.
- Statuses: `pending`, `accepted`, `held`, `refused`, `hidden`. Export and scoring see
  accepted, held and hidden sessions that have a record.
- D1, the export and the published files never hold frame timestamps.
- Device IDs only as a keyed hash; nothing logs a device key, an IP or a token.
- No database exists yet, so `0001_init.sql` is rewritten, not migrated.
- Plan 3's rulings carry, except Workers Paid, which this design retires.
- Conventional Commits, header at most 72 characters, body lines at most 100. Prose
  through the humanizer rules: no em or en dashes. No `eslint-disable`, `as any` or
  `as unknown as`; magic numbers are named.

## Review Focus

1. A pending session the maintainer hides before the hourly check: the export skips it
   (it has no record), and the check's later result answers 409 and changes nothing.
   Task 6.
2. A retry after a lost response is signed again, so its bytes differ: R2 keeps the first
   upload, nothing is reserved twice, and it counts once toward the daily limit. Task 5.
3. A gzip bomb, or a body over 1,500,000 bytes unpacked: refused with a clear issue, and
   the run goes on to the next session. Tasks 3 and 4.
4. A session the hourly run can't finish (its file is gone, or posting the result fails):
   the others are still checked, the run exits 1, and the session stays pending, or is
   refused when its file is gone. Task 4.
5. The budget runs out: an upload gets 503 with no R2 write; the hourly run stops reading
   files, leaves the rest pending and exits 1. Tasks 4 and 5.

## Amendments after the plan review

These override the task text below where they differ.

- **Budget window (Task 5).** Cloudflare bills R2 by the account's billing period, not
  the calendar month, so operations are counted per UTC day in
  `r2_budget (kind, day, used, PRIMARY KEY (kind, day))`, and a reservation succeeds
  only while the last 31 days' sum, plus this one, stays within the limit: one
  conditional `UPDATE ... RETURNING` on today's row, so it can't overshoot. Storage is
  the row `('storage', '')`. Rows older than 31 days are deleted as part of the batch.
- **Upload order (Task 5).** size → device → signature → an existing id answers 200 for
  its device, 409 for another → `INSERT ... SELECT ... WHERE (the device's sessions in
the last 24 hours) < 20 ON CONFLICT (id) DO NOTHING`, so the daily limit can't race;
  no change means a retry (the id exists) or 429 → reserve the bytes, then a Class A
  operation; if either fails, release what was reserved, delete the row and answer 503
  → `put`; a throw deletes the row, releases the bytes and rethrows → 202. A retry or a
  refusal reserves nothing. `readBytes` reads the stream and stops at the limit.
- **Pending only once stored (Task 6).** `GET /v1/intake/pending?after=<id>` lists
  pending rows that arrived more than 5 minutes ago, ordered by id, 50 a page, as
  `{ sessions, next }` (Task 4's `pendingPageSchema` gains `next`). A refusal updates
  the row first (409 when it isn't pending), then deletes the file, then releases its
  bytes, never below 0. A 409 leaves the file and the bytes alone.
- **Bounded results (Tasks 3, 4, 6).** A refusal keeps at most 20 issues, each path and
  message cut to 200 characters, since Zod's messages can echo an attacker's keys. The
  result post is capped at 65,536 bytes (413).
- **Hourly run (Task 4).** It pages pending sessions with the `after` cursor, so a
  session it can't finish never blocks the rest; it skips the pool export when nothing
  is pending; API errors carry their HTTP `status`; `checkSession` is wrapped so a
  throw becomes a failure. A missing file is refused with "The session's file was lost;
  send it again under a new id."
- **Approve (Task 5).** Held, or hidden with a record, becomes accepted; hidden without a
  record (hidden while pending) goes back to pending; anything else is 409. Tests in
  `moderation.test.ts`.
- **Housekeeping.** Task 5 commits `pnpm-lock.yaml` (no `tsx`) and deletes
  `api/src/generated`; Task 5, not Task 4, drops `invalid_session`. Task 7's end-to-end
  check deletes `api/.wrangler/state` first and passes `--catalog`, `--config` and both
  tokens. Task 7 drops `muninn-dataset` from `CLAUDE.md`, and the build fails with a
  clear message when a file passes Pages' 25 MiB limit (splitting `sessions.json` is
  left to the site plan). Task 8 checks the `muninn` Pages name is free first.

---

### Task 1: Check frame times and compute metrics faster

**Files:**

- Modify: `shared/src/runs/schema.ts` (`frameTimesNs`), `shared/src/scoring/metrics.ts`
- Test: `shared/src/runs/schema.test.ts`

**Interfaces:** same exports and results as before.

- [ ] **Step 1: Write the failing test** in `schema.test.ts`:

```ts
test.each([
  ["a negative frame time", [0, -1]],
  ["a fractional frame time", [0, 1.5]],
  ["a frame time past 2^53", [0, 2 ** 53]],
  ["a string among the frame times", [0, "1"]],
])("rejects %s with one issue for the whole list", (_name, frames) => {
  const result = submissionSchema.safeParse(withFrames(frames));
  expect(result.error?.issues.map((issue) => issue.path.join("."))).toEqual([
    "runs.0.frameTimesNs",
  ]);
});
```

`withFrames` replaces the first run's frame times in the recorded fixture.

- [ ] **Step 2:** `pnpm --filter @muninn/shared exec vitest run src/runs/schema.test.ts`.
      Expected: FAIL, paths end in `.1`.
- [ ] **Step 3:** `frameTimesNs: z.custom<number[]>(isFrameTimes, "must be whole
nanoseconds, 0 or more")`, where `isFrameTimes` is one loop with
      `Number.isSafeInteger` and `>= 0`.
- [ ] **Step 4:** run Step 2's command. Expected: PASS.
- [ ] **Step 5:** in `recordedMetrics`, collect the intervals into a `Float64Array`,
      counting stutters and the span in the same loop, `sort()` it natively and walk
      from the end for the 1% low. The existing metrics tests pin every result.
- [ ] **Step 6:** `scripts/check-shared.sh all`. Expected: PASS.
- [ ] **Step 7:** time it with a throwaway script (not committed): a 12-run 120 FPS
      submission through `JSON.parse`, `submissionSchema.parse` and `recordedMetrics`
      per run, median of 15 warm runs. Expected: under 15 ms (was about 40).
- [ ] **Step 8:** commit `perf(shared): check frame times in one pass and sort natively`.

### Task 2: Store sessions as per-run metrics

**Files:**

- Modify: `shared/src/runs/schema.ts`, `shared/src/scoring/score.ts`,
  `shared/src/index.ts`, `scoring/src/testing/fixtures.ts`, `api/src/sessions.ts`,
  `api/src/hold.ts`, `api/src/admin.ts`
- Test: `shared/src/scoring/score.test.ts`, `shared/src/runs/schema.test.ts`, scoring and
  api tests that build sessions

**Interfaces:**

- Produces (shared):
  - `SESSION_STATUSES = ["pending", "accepted", "held", "refused", "hidden"]`,
    `SessionStatus`; `EXPORTED_STATUSES = ["accepted", "held", "hidden"]`.
  - `measuredRunSchema`: the run fields plus `averageFps`, `onePercentLowFps` and
    `stuttersPerMinute`, each a number of 0 or more, or null; `MeasuredRun`.
  - `sessionRecordSchema`: strict, the submission fields, `entry: "recorded" | "typed"`,
    `runs`: 2 to `MAX_RUNS` measured runs; `SessionRecord`.
  - `sessionSchema`: a record plus `submittedAt` and `status` (one of
    `EXPORTED_STATUSES`); `Session`. `RecordedSession` and `TypedSession` go away.
  - `measureRuns(submission: Submission): MeasuredRun[]` and
    `toRecord(submission: Submission): SessionRecord` in `shared/src/scoring/score.ts`.
  - `ScoringInput = Pick<SessionRecord, "entry" | "runs" | "targetFps">`;
    `scoreRuns(session: ScoringInput, weights: RunScoreWeights): ScoredRun[]`.

- [ ] **Step 1: Write the failing tests** in `score.test.ts`:
  - "measures a recorded run and drops its frame times": a 60 FPS recorded submission
    gives `averageFps` and `onePercentLowFps` close to 60, `stuttersPerMinute` 0, and
    no `frameTimesNs` key on any run.
  - "measures a run with fewer than two frames as nulls": `frameTimesNs: [0]`, crashed,
    gives all three null.
  - "copies a typed run's numbers, with no stutters": 55 and 48 give
    `{ averageFps: 55, onePercentLowFps: 48, stuttersPerMinute: null }`.
  - The existing `scoreRuns` cases go through `toRecord` and keep their expected numbers.
  - In `schema.test.ts`: `sessionSchema` rejects a run that has `frameTimesNs`.
- [ ] **Step 2:** `pnpm --filter @muninn/shared exec vitest run`. Expected: FAIL.
- [ ] **Step 3:** implement. `scoreRuns` keeps the typed average-only rule (any typed run
      without a 1% low scores every run on its average); a run with a null average
      scores null.
- [ ] **Step 4:** run Step 2's command. Expected: PASS.
- [ ] **Step 5:** scoring fixtures build a submission and store `toRecord` of it;
      `pnpm --filter @muninn/scoring test`. Expected: PASS with unchanged numbers.
- [ ] **Step 6:** the Worker stores `JSON.stringify(toRecord(submission))` in the body
      column, `holdCheck` scores the record, and `approveSession` reads the stored
      record with `sessionRecordSchema`. Export tests expect the record with
      `submittedAt` and `status`. `scripts/check-api.sh test`. Expected: PASS.
- [ ] **Step 7:** `scripts/check-shared.sh all && scripts/check-scoring.sh all &&
scripts/check-api.sh all`. Expected: PASS.
- [ ] **Step 8:** commit `feat(shared): store sessions as per-run metrics`.

### Task 3: Check a session the way the hourly job will

**Files:**

- Create: `scoring/src/rules.ts` and `rules.test.ts` (copied from `api/src/rules.ts` and
  its test, with the catalog shape from `api/src/bundle.ts`), `scoring/src/hold.ts`,
  `hold.test.ts`, `scoring/src/check.ts`, `check.test.ts`
- Modify: `scoring/src/testing/fixtures.ts` (the rules test catalog from
  `api/test/fixtures.ts`), `shared/src/api/schema.ts`, `shared/src/index.ts`

**Interfaces:**

- Consumes: `toRecord`, `scoreRuns`, `sessionPairs`, `Session`, `SessionRecord`.
- Produces:
  - shared: `issueSchema` (exported), `heldPairSchema = { a, b, logRatio,
medianLogRatio: number | null }`, `HeldPair`; `heldSessionSchema.pairs` uses it.
    `MAX_UPLOAD_BYTES = 1_000_000`. `pendingSessionSchema = { id, deviceKey,
submittedAt }`, `PendingSession`. `intakeResultSchema`, a union on `status`:
    `{ status: "accepted", record }`, `{ status: "held", record, pairs: HeldPair[] }`,
    `{ status: "refused", issues: Issue[] (at least 1) }`; `IntakeResult`.
  - `RuleCatalog`, `ruleCatalog(catalog: Catalog, config: ScoringConfig): RuleCatalog`,
    `lookup<T>(record: Readonly<Record<string, T>>, key: string): T | undefined` and
    `sessionIssues(submission: Submission, rules: RuleCatalog): Issue[]` in `rules.ts`.
  - `holdCheck(record: SessionRecord, pool: readonly Session[], hiddenDevices:
ReadonlySet<string>, rules: RuleCatalog): { hold: boolean; pairs: HeldPair[] }` in
    `hold.ts`. A pool session counts when it's accepted, from another device that isn't
    hidden, with the same GPU group (through its Thor model), console, player and game.
    One vote per device: the median of that device's ratios for the pair.
  - `checkSession(pending: PendingSession, gzipped: Uint8Array, rules: RuleCatalog,
pool: readonly Session[], hiddenDevices: ReadonlySet<string>): IntakeResult` in
    `check.ts`.

- [ ] **Step 1:** copy the rules and their tests, swapping `WorkerBundle` for
      `RuleCatalog` and the fixtures for scoring's. `pnpm --filter @muninn/scoring exec
vitest run src/rules.test.ts`. Expected: PASS (a copy: same tests, same behavior).
- [ ] **Step 2: Write the failing hold tests** in `hold.test.ts`:
  - "never holds while fewer than three other devices have compared the pair": two
    devices at ratio 1, the session at 10: `hold` false, `medianLogRatio` null.
  - "holds a pair more than three times off the median": three devices at 1; the
    session at 3.1 is held, at 2.9 it isn't.
  - "gives each device one vote": device A with ten sessions at 10, B, C and D at 1; a
    session at 1 isn't held.
  - "leaves out the session's own device, hidden devices, held and hidden sessions, and
    other games, players, consoles and GPU groups": three such pool sessions give a null
    median.
- [ ] **Step 3:** `pnpm --filter @muninn/scoring exec vitest run src/hold.test.ts`.
      Expected: FAIL.
- [ ] **Step 4:** port `api/src/hold.ts` to a pure function over the pool.
- [ ] **Step 5:** run Step 3's command. Expected: PASS.
- [ ] **Step 6: Write the failing check tests** in `check.test.ts`, with a `gzip(text)`
      helper over `gzipSync`:
  - "accepts a valid session and returns its record": status `accepted`, `record.id` is
    the pending id, and no run has `frameTimesNs`.
  - "holds an outlier and returns its pairs".
  - "refuses" table, each with the issue path it names: bytes that aren't gzip (`""`);
    a gzip that unpacks past `MAX_BODY_BYTES` (`""`, the message names 1,500,000
    bytes); bytes that aren't UTF-8 (`""`); text that isn't JSON (`""`); a missing
    `game` (`"game"`); an `id` other than the pending one (`"id"`); a `deviceKey` other
    than the pending one (`"deviceKey"`); `signedAt` 11 minutes before or after arrival
    (`"signedAt"`); Thor model `"constructor"` (`"thorModel"`).
  - "accepts a session signed 9 minutes before it arrived".
- [ ] **Step 7:** `pnpm --filter @muninn/scoring exec vitest run src/check.test.ts`.
      Expected: FAIL.
- [ ] **Step 8:** implement: `gunzipSync(bytes, { maxOutputLength: MAX_BODY_BYTES })`,
      where a `RangeError` means too large and anything else means not gzip; a fatal
      `TextDecoder`; `JSON.parse`; `submissionSchema.safeParse`, with issue paths joined
      by `.`; the id, device and time checks; `sessionIssues`; then `toRecord` and
      `holdCheck`.
- [ ] **Step 9:** run Step 7's command, then `scripts/check-scoring.sh all`. Expected:
      PASS.
- [ ] **Step 10:** commit `feat(scoring): check sessions and hold outliers in Node`.

### Task 4: Run the hourly check from the CLI

**Files:**

- Modify: `shared/src/api/schema.ts`, `shared/src/index.ts`, `scoring/src/releases.ts`
  (`HttpResponse.arrayBuffer()`, `Fetcher` init `body?: string`), `scoring/src/api.ts`,
  `scoring/src/cli.ts`, and the fake responses in `releases.test.ts` and `cli.test.ts`
- Create: `scoring/src/intake.ts`, `scoring/src/intake.test.ts`

**Interfaces:**

- Produces the API contract Tasks 5 and 6 serve:
  - `PUT /v1/sessions/<id>` answers `receivedSchema = { id, status }` (any
    `SessionStatus`); `GET /v1/sessions/<id>` answers `sessionStatusSchema = { id,
status, issues? }`.
  - With `Authorization: Bearer <INTAKE_TOKEN>`: `GET /v1/intake/pending` answers
    `pendingPageSchema = { sessions: PendingSession[] }`, oldest first, at most 50;
    `GET /v1/intake/sessions/<id>/raw` answers the stored gzip bytes, 404 `not_found`,
    or 503 `over_budget`; `POST /v1/intake/sessions/<id>` takes an `IntakeResult` and
    answers `receivedSchema`, or 409 `conflict` when the session isn't pending.
  - `API_ERROR_CODES` drops `invalid_session` and adds `over_budget`.
  - `pendingSessions(access)`, `rawSession(access, id): Promise<Uint8Array>` and
    `reportResult(access, id, result)` in `scoring/src/api.ts`. Errors keep the
    `"<METHOD> <path> failed: HTTP <status>"` form.
  - `runIntake(exportAccess: ApiAccess, intakeAccess: ApiAccess, rules: RuleCatalog,
now: Date): Promise<IntakeSummary>`, with `IntakeSummary = { accepted, held,
refused: number; failed: { id: string; reason: string }[]; outOfBudget: boolean }`.
  - `score intake --api <url> --catalog <dir> --config <file>`, with
    `MUNINN_EXPORT_TOKEN` and `MUNINN_INTAKE_TOKEN`. It prints
    `Checked N session(s): A accepted, H held, R refused.`, a line `<id> failed:
<reason>` for each failure, and `Stopped: the R2 read budget is used up.` It exits 1
    when anything failed or it stopped.

`runIntake`: export the pool once. Then ask for pending pages until a page has no id not
yet handled, or 1,000 sessions are handled. For each pending session: read its file (a
404 is refused with "The session's file is missing. Send it again."; a 503 stops the
run; any other error is a failure), check it, report it (an error is a failure), and add
an accepted record to the pool so later sessions in the run count it.

- [ ] **Step 1: Write the failing tests** in `intake.test.ts`, against a fake API that
      keeps pending sessions, files and reported results in memory:
  - "checks every pending session and reports each result": valid, invalid and outlier
    sessions report accepted, refused and held.
  - "counts a session accepted earlier in the run toward later medians".
  - "refuses a session whose file is missing".
  - "keeps going after a report fails, and lists the failure".
  - "stops reading files once the budget is used up": the second read answers 503, the
    third is never asked for, and `outOfBudget` is true.
  - "handles a session once even when the API keeps listing it".
  - In `cli.test.ts`: a missing `MUNINN_INTAKE_TOKEN` is a usage error ("set
    MUNINN_INTAKE_TOKEN to call the API"); a run prints the summary line; a failure
    exits 1.
- [ ] **Step 2:** `pnpm --filter @muninn/scoring exec vitest run src/intake.test.ts
src/cli.test.ts`. Expected: FAIL.
- [ ] **Step 3:** implement.
- [ ] **Step 4:** run Step 2's command, then `scripts/check-scoring.sh all &&
scripts/check-shared.sh all`. Expected: PASS.
- [ ] **Step 5:** commit `feat(scoring): check pending sessions hourly through the API`.

### Task 5: Take sessions unread, within the R2 budget

**Files:**

- Rewrite: `api/migrations/0001_init.sql`, `api/src/sessions.ts`, `sessions.test.ts`
- Create: `api/src/budget.ts`, `budget.test.ts`
- Modify: `api/wrangler.jsonc` (`r2_buckets` binding `SESSIONS`: `muninn-sessions`,
  staging `muninn-sessions-staging`; `vars.R2_BUDGET_PERCENT`: "80", staging "10"),
  `api/src/app.ts`, `api/src/index.ts`, `api/src/http.ts`, `api/src/admin.ts`,
  `api/src/export.ts`, `api/test/fixtures.ts`, `api/test/env.d.ts`,
  `api/vitest.config.ts`, `api/package.json` (no `bundle` step, no `tsx`),
  `scripts/check-api.sh`, `.github/workflows/api-deploy.yml` (no bundle step; paths
  `api/**`, `shared/**`, the lockfile), `knip.json`, `cspell.config.yaml`, `.gitignore`
- Delete: `api/src/bundle.ts`, `bundle.test.ts`, `rules.ts`, `rules.test.ts`, `hold.ts`,
  `api/scripts/`

**Interfaces:**

- Consumes: Task 4's schemas.
- Produces:
  - `sessions (id PK, device_key FK, submitted_at, status CHECK the five statuses,
raw_bytes INTEGER NOT NULL, record TEXT, issues TEXT, hold_pairs TEXT)`, indexes on
    `(device_key, submitted_at)` and `(status, submitted_at)`; `r2_budget (key PK,
used INTEGER NOT NULL)`. `devices` is unchanged.
  - `rawKey(id: string): string` (`sessions/<id>.json.gz`) in `sessions.ts`.
  - `R2_FREE_TIER = { storageBytes: 10_000_000_000, classA: 1_000_000, classB:
10_000_000 }`; `reserveOperation(env: Env, kind: "class-a" | "class-b", now: Date):
Promise<boolean>`; `reserveBytes(env: Env, bytes: number): Promise<boolean>`;
    `releaseBytes(env: Env, bytes: number): Promise<void>` in `budget.ts`. Keys are
    `storage`, `class-a:<YYYY-MM>` and `class-b:<YYYY-MM>` (UTC). The limit is the free
    amount times `R2_BUDGET_PERCENT` / 100, rounded down; a value other than a whole
    number from 1 to 100 refuses everything.
  - `Context = { now }`; `createApp(now?: () => Date)`; `readBytes(request, limit)` in
    `http.ts`.

Each reservation is one batch: `INSERT INTO r2_budget (key, used) VALUES (?, 0) ON
CONFLICT (key) DO NOTHING`, then `UPDATE r2_budget SET used = used + ? WHERE key = ? AND
used + ? <= ? RETURNING used`. It succeeds when the update returns a row, so concurrent
requests can't overshoot.

`PUT /v1/sessions/<id>` (lowercase UUID): size (413) → device (401 `unknown_device`) →
signature over the raw bytes (401 `bad_signature`) → an existing id answers 200 with its
status for the same device, 409 for another → daily limit (429) → reserve the bytes,
then a Class A operation, releasing the bytes if that fails (503 `over_budget`) →
`INSERT ... ON CONFLICT (id) DO NOTHING`, where no change releases the bytes and answers
as a retry → R2 `put` with content type `application/gzip`, where a throw deletes the
row, releases the bytes and rethrows → 202 `{ id, status: "pending" }`.

`GET /v1/sessions/<id>`: `{ id, status }`, plus `issues` when refused; 404 when unknown.
The export sends only accepted, held and hidden rows that have a record, 200 to a page.
`listHeld` reads `hold_pairs`; `approveSession` turns held into accepted.

- [ ] **Step 1: Write the failing tests.** `budget.test.ts`:
  - "reserves operations up to the month's budget, then refuses" (set `used` near the
    limit with SQL).
  - "starts a new count each UTC month".
  - "reserves bytes up to the storage budget and frees them again".
  - "refuses everything when R2_BUDGET_PERCENT isn't a whole number from 1 to 100".
  - `sessions.test.ts`:
  - "stores a signed session unread and answers 202 pending": R2 holds the exact bytes,
    and `GET` answers pending.
  - "answers a retry with the stored status without storing it again": R2 keeps the
    first bytes, and the Class A count rose once.
  - "answers 409 when another device used the id".
  - "refuses the 21st session in 24 hours, counting refused ones and not older ones".
  - "refuses an unknown device, a bad signature, and a body over MAX_UPLOAD_BYTES".
  - "answers 503 without writing to R2 when the upload budget is used up", once for
    Class A and once for storage.
  - "removes the row and frees the bytes when R2 fails".
  - "takes two copies sent at once as an upload and a retry": statuses 202 and 200.
  - "has nothing at an uppercase id"; `GET` of an unknown id is 404; a refused
    session's `GET` includes its issues.
  - Export: "leaves out pending, refused and hidden sessions without a record".
- [ ] **Step 2:** `scripts/check-api.sh test`. Expected: FAIL.
- [ ] **Step 3:** implement, and delete the bundle, rules and hold files.
- [ ] **Step 4:** `scripts/check-api.sh all && scripts/check-base.sh all`. Expected:
      PASS.
- [ ] **Step 5:** commit `feat(api): take sessions unread into R2 within a budget`.

### Task 6: Hand pending sessions to the hourly check

**Files:**

- Create: `api/src/intake.ts`, `api/src/intake.test.ts`
- Modify: `api/src/app.ts` (routes; `Env.INTAKE_TOKEN`), `api/vitest.config.ts`,
  `api/test/env.d.ts`

**Interfaces:** serves Task 4's intake endpoints. The raw read reserves a Class B
operation first (503 `over_budget`, no R2 call). The result post validates with
`intakeResultSchema` (400 `invalid_body`); then the row must exist (404) and be pending
(409); `record.id` and `record.deviceKey` must match the row (400 `invalid_body`); the
update has `WHERE id = ? AND status = 'pending'` (409 when it changes nothing). A refusal
deletes the file and releases its bytes.

- [ ] **Step 1: Write the failing tests:**
  - "refuses each intake endpoint without the intake token" (the export token too).
  - "lists only pending sessions, oldest first, at most 50".
  - "serves a pending session's bytes"; "answers 404 for a missing file"; "answers 503
    without reading R2 when the read budget is used up".
  - "records an accepted result, which the export then sends".
  - "records a held result, which the held list shows with its pairs".
  - "records a refusal, deletes the file and frees its bytes", and `GET` shows the
    issues.
  - "answers 409 for a session that isn't pending, such as one hidden while pending",
    and the export still leaves it out.
  - "refuses a record whose id or device doesn't match the session".
- [ ] **Step 2:** `scripts/check-api.sh test`. Expected: FAIL.
- [ ] **Step 3:** implement.
- [ ] **Step 4:** `scripts/check-api.sh all`. Expected: PASS.
- [ ] **Step 5:** commit `feat(api): hand pending sessions to the hourly check`.

### Task 7: Check hourly, publish to Pages, and document

**Files:**

- Create: `.github/workflows/intake.yml`
- Modify: `.github/workflows/nightly.yml`, `api/README.md`, `CLAUDE.md`,
  `docs/superpowers/plans/2026-12-10-muninn-api.md` (Task 11: "Replaced by Plan 3b,
  Task 8")

- [ ] **Step 1:** `intake.yml`: cron `41 * * * *` and `workflow_dispatch`; jobs
      `intake-staging` and `intake-production`, each `if: vars.CLOUDFLARE_ACCOUNT_ID !=
''`, in the GitHub environment of the same name, with concurrency `intake-<env>`
      not cancelled. Steps: checkout, pnpm, node, install, then `score intake` with the
      environment's `MUNINN_API_URL` variable and its `MUNINN_EXPORT_TOKEN` and
      `MUNINN_INTAKE_TOKEN` secrets.
- [ ] **Step 2:** `nightly.yml`: gate on `vars.CLOUDFLARE_ACCOUNT_ID`; build into
      `$RUNNER_TEMP/site/data`; publish with `wrangler pages deploy "$RUNNER_TEMP/site"
--project-name muninn --branch main`, the Cloudflare token given to that step only.
- [ ] **Step 3:** `actionlint` and `zizmor .github/workflows`. Expected: no findings.
- [ ] **Step 4:** docs. `api/README.md`: `PUT` with a gzip body and no
      `Content-Encoding` header, the signature over the compressed bytes, the statuses,
      `GET` status, the intake endpoints, 503 `over_budget`, and the caps. `CLAUDE.md`:
      the `intake` command and its tokens, the workflows, no bundle step. Humanizer
      rules.
- [ ] **Step 5: End-to-end check (not committed).** Run `wrangler dev` with the five
      secrets in `api/.dev.vars` and local migrations. A throwaway Node script registers
      a key pair and sends a valid and an invalid gzipped, signed session. Then run
      `score intake --api http://localhost:8787`. Expected: `Checked 2 session(s): 1
accepted, 0 held, 1 refused.` `score export` writes one session with no
      `frameTimesNs`, and `GET` of the invalid one shows refused with issues. Stop the
      dev server by its process ids.
- [ ] **Step 6:** `scripts/check-base.sh all`, then the api, scoring and shared checks.
      Expected: PASS.
- [ ] **Step 7:** commit `ci: check sessions hourly and publish the dataset to Pages`.

### Task 8: Maintainer setup (replaces Plan 3, Task 11)

Stop and ask the maintainer before each step; each changes their accounts.

The site is a static-assets Worker, `muninn-thor` (`site/wrangler.jsonc`), not a Pages
project: `muninn.pages.dev` belongs to someone else, and wrangler 4.170 hands Pages over
to Workers. The nightly job's `wrangler deploy` creates it.

- [ ] R2 is enabled (done by the maintainer).
- [ ] Create D1 `muninn` and `muninn-staging`, two KV namespaces, the private R2 buckets
      `muninn-sessions` and `muninn-sessions-staging`. Put the ids in `wrangler.jsonc` and
      commit.
- [ ] Set the Worker secrets in both environments, each a fresh random value:
      `DEVICE_KEY_SECRET`, `IP_HASH_SECRET`, `EXPORT_TOKEN`, `INTAKE_TOKEN`,
      `ADMIN_TOKEN`.
- [ ] GitHub: repository variable `CLOUDFLARE_ACCOUNT_ID`; repository secret
      `CLOUDFLARE_API_TOKEN` (a CI token with Workers Scripts, D1, Workers KV Storage,
      and Workers R2 Storage, separate from the local one); environments
      `staging` and `production`, each with the variable `MUNINN_API_URL` and the
      secrets `MUNINN_EXPORT_TOKEN` and `MUNINN_INTAKE_TOKEN`. Run `apply-settings.sh`
      for the required api checks.
- [ ] Run the deploy workflow, then intake, then nightly, and check that
      `https://muninn-thor.theprismsystem965.workers.dev/data/catalog.json` loads.
