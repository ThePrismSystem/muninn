# Muninn API implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Cloudflare Worker that registers devices, takes signed sessions, checks them
against the spec's rules and stores them in D1, plus the nightly job that exports D1,
scores it and publishes the dataset to R2.

**Architecture:** `api/` is a new workspace package: a plain `fetch` Worker with a small
router, D1 through its binding, KV for the short-lived IP counts, and Web Crypto for
hashing and signatures. The catalog
and scoring settings are bundled into the Worker at build time, so a request never
parses them. Run scoring moves from `scoring/` to `shared/` so the Worker's hold check
compares drivers exactly as the nightly scoring does. The nightly job and the
maintainer's moderation commands are new `score` CLI commands that call the Worker.

**Tech Stack:** Cloudflare Workers, D1, R2, Wrangler 4.170.0,
`@cloudflare/vitest-pool-workers` 0.23.0 with `@vitest/coverage-istanbul` 4.1.12,
TypeScript, Zod 4, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` ("Validation", "Identity
and abuse", "Architecture", "Names and addresses").

## Global Constraints

- The server is the authority on validation. The app validates too, but only for early
  feedback.
- Device key: HMAC-SHA256 with the server-side secret `DEVICE_KEY_SECRET` over the
  Android ID, as 64 lowercase hex characters. The raw ID is never stored, logged,
  returned or published.
- Signatures: EC P-256 with SHA-256. Android's keystore gives DER signatures and
  X.509 SubjectPublicKeyInfo public keys, both sent base64-encoded.
- No frame rate above 120 FPS. The 1% low can't exceed the average. Zero FPS is
  rejected unless the run is marked crashed. A recorded run must cover 60 seconds, and
  its frame count must match its duration. A session needs at least two drivers.
- Hold a session when a driver pair's ratio is more than 3 times, or less than a third
  of, the current median ratio for that game and pair.
- At most 20 sessions per device a day, and 3 new devices per IP address a day. The IP
  is counted under a keyed hash (`IP_HASH_SECRET`) and kept for 24 hours only.
- Debug builds submit to a staging Worker and database.
- Never log request bodies, Android IDs, IP addresses or secrets.
- Dependencies: the newest stable release at least 7 days old; actions pinned to SHAs.
- Every new part gets its check script, CI jobs, required checks and Codecov flag.
- The Worker runs on the Workers Paid plan ($5 a month), the fallback the spec names for
  when the free plan's 10 ms of CPU doesn't fit. A 12-run recorded session at 120 FPS
  takes about 40 ms to check. Paid also raises D1's cap from 500 MB to 10 GB, enough to
  keep raw nanosecond frame times. Still keep requests cheap: verify the signature
  before parsing, and export stored text without parsing it.
- Worker observability (invocation logs) stays off, since those logs hold IP addresses.

## Review Focus

- A game capped at a true 120 FPS records an average a hair over 120 from timestamp
  jitter. It must be accepted; 125 must not.
- A retry after a lost response (same session id, same device) gets the same answer,
  stores the session once and counts once toward the daily limit.
- A reinstalled app (same Android ID, new key pair) registers as the same device: the
  old key stops working, and it doesn't count as a new device for the IP limit.
- The first sessions for a game, before three other devices have compared that pair,
  are never held.
- One device sending many sessions can't move the median that decides holds.

---

### Task 1: Move run scoring into shared

**Files:**

- Move: `scoring/src/{metrics,score,pairs}.ts` and their tests to
  `shared/src/scoring/`
- Modify: `shared/src/index.ts`, every importer in `scoring/src/`

**Interfaces:**

- Produces, from `@muninn/shared`: `recordedMetrics`, `RecordedMetrics`, `runScore`,
  `RunScoreWeights`, `scoreRuns`, `ScoredRun`, `sessionPairs`, `PairObservation`.
  `scoreRuns` takes `Pick<Session, "entry" | "runs" | "targetFps">` (as a union over
  the entry modes) instead of a whole `Session`, so the Worker can score a submission;
  everything else is unchanged.

- [ ] **Step 1:** `git mv` the three files and their tests, fix the import paths
      (`@muninn/shared` becomes relative inside shared), export them from
      `shared/src/index.ts`, and point `scoring/src/` at `@muninn/shared`.
- [ ] **Step 2:** Run `scripts/check-shared.sh all` and `scripts/check-scoring.sh all`.
      Expected: both pass with the same test count as before in total (36 + 74).
- [ ] **Step 3:** Commit `refactor(shared): move run scoring into shared`.

### Task 2: Submission and API schemas

**Files:**

- Modify: `shared/src/runs/schema.ts`, `shared/src/runs/schema.test.ts`
- Create: `shared/src/api/schema.ts`, `shared/src/api/schema.test.ts`

**Interfaces:**

- Produces in `fields.ts`: `label`, a trimmed string of 1 to 100 characters with no
  control characters. The session's free-text fields (`gpu`, `androidBuild`,
  `playerVersion`, `performanceMode`, `fanSetting`, the stock driver `version` and the
  custom driver `release`) use it, since all of them get published.
- Produces in `runs/schema.ts`: `MAX_RUNS = 12`; `submissionSchema`, the session as the
  app sends it: every session field except `status` and `submittedAt`, with
  `signedAt: z.iso.datetime()`. `sessionSchema` gains `signedAt` too (the export
  passes the stored text through) and caps runs at `MAX_RUNS`. Types `Submission`,
  `RecordedSubmission`, `TypedSubmission`.
- Produces in `api/schema.ts`:

```ts
export const registrationSchema; // { androidId: /^[0-9a-f]{1,16}$/, publicKey: base64 (1..200 chars), signedAt: iso }
export const registeredSchema; // { deviceKey }
export const acceptedSchema; // { id: uuid, status: SESSION_STATUSES } (a retry can find "hidden")
export const MAX_BODY_BYTES = 1_500_000; // under D1's 2,000,000-byte row limit
export const apiErrorSchema; // { error: ApiErrorCode, message: text, issues?: { path: string, message: string }[] }
export const API_ERROR_CODES; // invalid_json, invalid_body, too_large, unknown_device, bad_signature,
//                               stale_signature, invalid_session, daily_limit, registration_limit,
//                               conflict, unauthorized, not_found, method_not_allowed
export const exportPageSchema; // { sessions: Session[], next: uuid | null }
export const hiddenDevicesSchema; // { hiddenDevices: deviceKey[] }
export const heldSessionSchema; // { id, device: pseudonym, submittedAt, console, player, game,
//                                   pairs: { a, b, logRatio, medianLogRatio }[] }
```

- [ ] **Step 1: Write the failing tests.** A submission parses for each entry mode; it
      rejects `status` and `submittedAt` (strict), and 13 runs. A session with 13 runs
      fails. A `label` field rejects 101 characters, a newline and an empty string after
      trimming. A registration rejects an uppercase or 17-character Android ID. An
      export page round-trips a session.
- [ ] **Step 2:** Run `pnpm --filter @muninn/shared test`. Expected: the new tests fail.
- [ ] **Step 3:** Implement. Share the field objects between the session and submission
      unions rather than repeating them.
- [ ] **Step 4:** Run `scripts/check-shared.sh all`. Expected: pass.
- [ ] **Step 5:** Commit `feat(shared): add the submission and API schemas`.

### Task 3: The api package and its checks

**Files:**

- Create: `api/package.json`, `api/tsconfig.json`, `api/wrangler.jsonc`,
  `api/vitest.config.ts`, `api/migrations/0001_init.sql`, `api/scripts/bundle.ts`,
  `api/src/index.ts`, `api/src/app.ts`, `api/src/http.ts`, `api/src/bundle.ts`,
  `api/src/app.test.ts`, `api/src/bundle.test.ts`, `api/test/setup.ts`,
  `api/test/fixtures.ts`,
  `scripts/check-api.sh`, `.github/workflows/api.yml`
- Modify: `pnpm-workspace.yaml`, `knip.json`, `cspell.config.yaml`, `codecov.yml`,
  `.github/repo-standards.json`, `.gitignore`, `CLAUDE.md`

**Interfaces:**

- `api/src/bundle.ts`:

```ts
/** What the Worker needs from the catalog and the scoring config, in lookup form. */
export interface WorkerBundle {
  readonly thorModels: Readonly<Record<string, GpuGroupId>>;
  readonly players: Readonly<
    Record<
      string,
      {
        kind: "emulator" | "native-port";
        consoles: string[];
        vulkan: boolean;
        customDrivers: boolean;
      }
    >
  >;
  readonly games: Readonly<Record<string, string[]>>; // console → game ids, native ports included
  readonly driverSources: readonly string[];
  readonly runScoreWeights: RunScoreWeights;
  readonly minDevices: number;
}
export function workerBundle(catalog: Catalog, config: ScoringConfig): WorkerBundle;
```

- `api/src/app.ts`: `export interface Env { DB: D1Database; REGISTRATIONS: KVNamespace;
DEVICE_KEY_SECRET: string; IP_HASH_SECRET: string; EXPORT_TOKEN: string; ADMIN_TOKEN:
string }` and
  `export function createApp(bundle: WorkerBundle, now?: () => Date): { fetch(request:
Request, env: Env): Promise<Response> }`.
- `api/src/http.ts`: `json(body, status)` and `apiError(code, message, status,
issues?)`, both `Response`s.
- `api/test/fixtures.ts`: `testBundle`, and request helpers later tasks add to.

D1 schema (`0001_init.sql`):

```sql
CREATE TABLE devices (
  device_key TEXT PRIMARY KEY,
  pseudonym TEXT NOT NULL UNIQUE,
  public_key TEXT NOT NULL,
  hidden INTEGER NOT NULL DEFAULT 0,
  registered_at TEXT NOT NULL,
  rekeyed_at TEXT
);
CREATE TABLE sessions (
  id TEXT PRIMARY KEY,
  device_key TEXT NOT NULL REFERENCES devices (device_key),
  submitted_at TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('accepted', 'held', 'hidden')),
  body TEXT NOT NULL -- the submission JSON, as signed
);
CREATE INDEX sessions_by_device ON sessions (device_key, submitted_at);
CREATE TABLE pair_ratios (
  session_id TEXT NOT NULL REFERENCES sessions (id),
  device_key TEXT NOT NULL,
  gpu_group TEXT NOT NULL, console TEXT NOT NULL, player TEXT NOT NULL, game TEXT NOT NULL,
  a TEXT NOT NULL, b TEXT NOT NULL,
  log_ratio REAL NOT NULL,
  PRIMARY KEY (session_id, a, b)
);
CREATE INDEX pair_ratios_by_combo ON pair_ratios (gpu_group, console, player, game, a, b);
```

IP counts live in KV, not D1, so they expire on their own and never reach D1's
Time Travel backups.

- [ ] **Step 1: Scaffold.** `package.json` (`@muninn/api`, scripts `bundle` = `tsx
scripts/bundle.ts`, `lint`, `typecheck` = `pnpm bundle && tsc`, `test` and
      `test:coverage` both running `pnpm bundle` first, `spell`), dependencies
      `@muninn/shared` and `zod`, dev dependencies wrangler, the pool, istanbul and tsx.
      `wrangler.jsonc`: name `muninn-api`, `main` `src/index.ts`, a current
      `compatibility_date`, `observability.enabled: false`, D1 binding `DB` (`muninn`,
      id filled in by Task 11), KV binding `REGISTRATIONS`, and `env.staging` with name
      `muninn-api-staging` and its own database and namespace. `scripts/bundle.ts` loads the repo catalog and `scoring/config.json`
      and writes `api/src/generated/bundle.json` (git-ignored); `src/index.ts` imports
      it and exports `createApp(bundle)`. The Vitest config follows the pool's README
      for its version, with the four secrets as test bindings and `test/setup.ts`
      applying the migrations. `scripts/` runs on Node and `src/` on the Workers
      runtime; give each its own tsconfig if their ambient types clash.
- [ ] **Step 2: Write the failing tests** in `app.test.ts`: an unknown path answers 404
      `not_found`; `GET /v1/sessions` answers 405 `method_not_allowed`; both bodies
      parse with `apiErrorSchema`. In a `bundle.test.ts`: `workerBundle` lists a native
      port as a game of each console it lists, marks a player without `customDrivers`
      as `customDrivers: false`, and maps each Thor model to its GPU group.
- [ ] **Step 3:** Run `pnpm --filter @muninn/api test`. Expected: fail.
- [ ] **Step 4:** Implement the router in `app.ts` (route table of method and path
      pattern; later tasks add routes) and `workerBundle`.
- [ ] **Step 5: Wire the checks.** `scripts/check-api.sh` with `lint typecheck test
quality`, running `bundle` before any step, since type-aware ESLint and knip need the
      generated file; `api.yml` as a copy of `scoring.yml` for `api`; the `api` Codecov flag
      and `after_n_builds: 4`; the four `api-*` required checks; knip and cspell for
      the workspace; the api row in CLAUDE.md's tables.
- [ ] **Step 6:** Run `scripts/check-api.sh all` and `scripts/check-base.sh all`.
      Expected: pass.
- [ ] **Step 7:** Commit `feat(api): add the Worker package and its checks`.

### Task 4: Keys, hashes and signatures

**Files:**

- Create: `api/src/crypto.ts`, `api/src/crypto.test.ts`

**Interfaces:**

```ts
export function deviceKeyFor(androidId: string, secret: string): Promise<string>; // HMAC-SHA256 hex
export function ipHash(ip: string, secret: string): Promise<string>; // HMAC-SHA256 hex
export function pseudonymFor(deviceKey: string): Promise<string>; // first 16 hex of SHA-256
/** True when signature (base64 DER ECDSA) signs body under publicKey (base64 SPKI). */
export function verifySignature(
  publicKey: string,
  signature: string,
  body: ArrayBuffer,
): Promise<boolean>;
export function derToRaw(der: Uint8Array): Uint8Array | null; // 64-byte r‖s, null when malformed
export function sameToken(given: string | null, expected: string): boolean; // constant time
```

- [ ] **Step 1: Write the failing tests.**
  - `deviceKeyFor("abc", "secret")` equals the RFC-style HMAC-SHA256 hex computed once
    in the test with Node's `createHmac` value pasted as a literal.
  - `pseudonymFor` of a device key equals the pseudonym `scoring`'s
    `devicePseudonym` gives for the same key (paste the value from a scoring run), so
    the moderation commands and the dataset name devices alike.
  - A key pair from `crypto.subtle.generateKey` signs a body; the raw signature
    converted to DER by a test helper verifies; a flipped body byte, another key, a
    truncated DER and a non-base64 header all give false, never a throw.
  - `derToRaw` pads a 31-byte `r` and strips a leading zero from a 33-byte `s`.
  - `sameToken` is false for null, a prefix and a different token.
- [ ] **Step 2:** Run the tests. Expected: fail.
- [ ] **Step 3:** Implement with Web Crypto only.
- [ ] **Step 4:** Run `scripts/check-api.sh test`. Expected: pass.
- [ ] **Step 5:** Commit `feat(api): hash device keys and verify signatures`.

### Task 5: Session rules

**Files:**

- Create: `api/src/rules.ts`, `api/src/rules.test.ts`

**Interfaces:**

```ts
export interface Issue {
  readonly path: string;
  readonly message: string;
}
/** Every rule the spec sets for a session that the schema can't, against the bundled catalog. */
export function sessionIssues(submission: Submission, bundle: WorkerBundle): Issue[];
```

Rules, each with its own test, path in the style `runs.1.frameTimesNs`:

- `thorModel`, `console`, `player` are in the catalog; the player runs the console and
  supports Vulkan; `game` is in the console's games. A native-port player's game is the
  port itself, and an emulator's game is never a native port.
- A custom driver's source is in the catalog and the player loads custom drivers. Any
  release tag is accepted: the app picks releases from the published catalog, and a
  release newer than the last nightly must still be accepted.
- At least two different drivers. Run `order` values are 0 to n − 1, each once.
- Typed: `averageFps` at most 120; `onePercentLowFps` at most `averageFps`; an
  `averageFps` of 0 only when the run is crashed.
- Recorded and not crashed: frame times strictly increase (SurfaceFlinger never
  repeats a present time); the first frame is at or before 1 second and the last is
  between 59 and 61 seconds, so the run covers the whole capture; `(frames − 1) / span`
  is at most 120 × 1.01. A crashed recorded run may have any frame times, including
  none.

- [ ] **Step 1: Write the failing tests**, one per rule, plus: a recorded run averaging
      120.4 FPS passes and one averaging 125 fails (Review Focus); frames spanning 55
      to 60 seconds fail; a valid session of each entry mode gives no issues.
- [ ] **Step 2:** Run them. Expected: fail.
- [ ] **Step 3:** Implement. Name the 60 s, 1 s, 120 FPS and 1% tolerance constants.
- [ ] **Step 4:** Run `scripts/check-api.sh test`. Expected: pass.
- [ ] **Step 5:** Commit `feat(api): check sessions against the spec's rules`.

### Task 6: Device registration

**Files:**

- Create: `api/src/devices.ts`, `api/src/devices.test.ts`
- Modify: `api/src/app.ts`, `api/test/fixtures.ts`

**Interfaces:**

- `POST /v1/devices`, body `registrationSchema`, header `Muninn-Signature` signing the
  raw body with the key in the body. Answers 201 `{ deviceKey }` for a new device and
  200 for a known one, whose public key is replaced (a reinstall).
- Test helpers: `newKeyPair()`, `signed(body, keyPair)` returning a `Request`.

- [ ] **Step 1: Write the failing tests.**
  - A new device gets 201, its device key equals `deviceKeyFor(androidId, secret)`,
    and D1 holds that key, its pseudonym and public key, and never the Android ID (scan
    every column of every table for it).
  - The same Android ID with a new key pair gets 200 and the same device key, and a
    session signed with the old key is then refused (asserted in Task 7).
  - Unsigned, wrongly signed, and malformed bodies: 401 `bad_signature`, 400
    `invalid_body`, 400 `invalid_json`.
  - `signedAt` 11 minutes off the clock: 401 `stale_signature`, whose message names
    the device clock.
  - A fourth new device from one IP within 24 hours: 429 `registration_limit`; a
    re-key from that IP still works; another IP still registers. Two IPv6 addresses
    in one /64 share a count. Each KV key is the keyed hash plus a random suffix,
    with an expiration 24 hours out (read back from `list`), and no key or value
    holds the address.
- [ ] **Step 2:** Run them. Expected: fail.
- [ ] **Step 3:** Implement. The IP comes from `CF-Connecting-IP`; an IPv6 address is
      counted by its /64 prefix, since one host gets a whole /64. Each new device puts
      a key `<ipHash>:<uuid>` with `expirationTtl` 86400, and the count is a `list` of
      the hash's prefix.
- [ ] **Step 4:** Run `scripts/check-api.sh test`. Expected: pass.
- [ ] **Step 5:** Commit `feat(api): register devices`.

### Task 7: Session submission

**Files:**

- Create: `api/src/sessions.ts`, `api/src/hold.ts`, and their tests
- Modify: `api/src/app.ts`, `api/test/fixtures.ts`

**Interfaces:**

- `POST /v1/sessions`, body `submissionSchema` (at most `MAX_BODY_BYTES`), headers
  `Muninn-Device` (the device key) and `Muninn-Signature`. Order: size (413
  `too_large`), known device (401 `unknown_device`), signature over the raw bytes, so
  nothing is parsed for a forged request; then JSON, schema, and the body's
  `deviceKey` matching the header (400 `invalid_body`); retry (an id this device
  already stored answers 200 with the stored status, even when its signature has gone
  stale; another device's id is 409 `conflict`); freshness (10 minutes);
  `sessionIssues` (422 `invalid_session` with issues); the daily limit (429
  `daily_limit`: 20 sessions in the last 24 hours); then the hold check and insert.
  Answers 201 `acceptedSchema`.
- `api/src/hold.ts`:

```ts
/** ln 3: a ratio more than 3 times, or under a third of, the median. */
export const HOLD_LOG_RATIO;
/**
 * For each pair in the session, the median of each other visible device's median
 * accepted log ratio for the same GPU group, console, player, game and pair, when at
 * least minDevices devices have one. Hold when any pair is further than HOLD_LOG_RATIO
 * from its median.
 */
export function holdCheck(
  db: D1Database,
  submission: Submission,
  gpuGroup: GpuGroupId,
  bundle: WorkerBundle,
): Promise<{
  hold: boolean;
  pairs: { a: string; b: string; logRatio: number; medianLogRatio: number | null }[];
}>;
```

An accepted session's pairs go into `pair_ratios` in the same batch as the session.

- [ ] **Step 1: Write the failing tests.**
  - A valid recorded and a valid typed session: 201 `accepted`; the stored body is the
    exact signed text.
  - Each error path above, with its code and status.
  - The same session sent twice: 200 the second time, one row, and the daily count is
    1 (Review Focus). Sent again an hour later with its old signature, it still gets 200.
  - The 21st session within 24 hours: 429; one sent 24 hours after the first: 201.
  - A session signed with a device's old key after a re-key: 401 `bad_signature`.
  - Hold: with three other devices at a +20% ratio, a session at +300% is `held` and
    adds no `pair_ratios` rows; one at +40% is accepted. With two other devices, a
    +300% session is accepted (Review Focus). One device with 10 sessions at +300% and
    three devices at +20%: the median stays near +20% (Review Focus). Sessions of a
    hidden device and held sessions don't count toward the median.
- [ ] **Step 2:** Run them. Expected: fail.
- [ ] **Step 3:** Implement. Scores come from `scoreRuns` and `sessionPairs` with the
      bundle's weights, so a hold uses the same ratio the nightly scoring uses.
- [ ] **Step 4:** Run `scripts/check-api.sh test`. Expected: pass.
- [ ] **Step 5:** Commit `feat(api): take signed sessions and hold outliers`.

### Task 8: Export and moderation endpoints

**Files:**

- Create: `api/src/export.ts`, `api/src/admin.ts`, and their tests
- Modify: `api/src/app.ts`

**Interfaces:**

- Bearer `EXPORT_TOKEN`: `GET /v1/export/sessions?after=<id>` answers
  `exportPageSchema`, 20 sessions a page in id order, every status, each as a
  `Session`. The page is built as text: each stored body with `submittedAt` and
  `status` spliced in after its opening brace, so a page is never parsed.
  `GET /v1/export/hidden-devices` answers `hiddenDevicesSchema`.
- Bearer `ADMIN_TOKEN`: `GET /v1/admin/held` answers `heldSessionSchema[]`;
  `POST /v1/admin/sessions/<id>/approve` sets `accepted` and adds its pairs;
  `POST /v1/admin/sessions/<id>/hide` sets `hidden` and removes its pairs;
  `POST /v1/admin/devices/<pseudonym>/hide` and `/show` set the device's flag. Each
  answers 200 with the new state, or 404 `not_found`.
- A wrong or missing token is 401 `unauthorized`; the export token can't moderate and
  the admin token can't export.

- [ ] **Step 1: Write the failing tests** for each endpoint and the token rules, plus:
      45 sessions page as 20, 20, 5 with `next` null at the end, and every page parses
      with `exportPageSchema`; approving a held session makes it count toward the
      median; approving a hidden session shows it again.
- [ ] **Step 2:** Run them. Expected: fail.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run `scripts/check-api.sh all`. Expected: pass.
- [ ] **Step 5:** Commit `feat(api): export sessions and moderate them`.

### Task 9: Export and moderation commands

**Files:**

- Modify: `scoring/src/cli.ts`, `scoring/src/cli.test.ts`, `scoring/src/releases.ts`
  (the `Fetcher` takes an optional `method`)

**Interfaces:**

- `score export --api <url> --out <file>`, token from `MUNINN_EXPORT_TOKEN`: pages
  through the export and writes a `runExportSchema` file with `exportedAt` from the
  clock.
- `score held --api <url>`, `score approve --api <url> --session <id>`,
  `score hide-session …`, `score hide-device --api <url> --device <pseudonym>`,
  `score show-device …`, token from `MUNINN_ADMIN_TOKEN`. Each prints one line per
  result.
- Exit codes as now: 0 done, 1 failed (naming the endpoint and status), 2 usage
  (including a missing token).
- `score build` leaves out a session with a custom driver whose release isn't among
  its source's releases in `releases.json`, and prints how many it left out. The app
  only offers published releases, so this drops made-up driver names, never real
  data.

- [ ] **Step 1: Write the failing tests** with a fake fetcher: export joins three pages
      and the hidden devices; a 401 fails naming the endpoint; each moderation command
      sends the right method, path and token; a missing token is a usage error;
      `build` leaves out a session naming an unknown release and keeps the rest.
- [ ] **Step 2:** Run them. Expected: fail.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run `scripts/check-scoring.sh all`. Expected: pass.
- [ ] **Step 5:** Commit `feat(scoring): export from the API and moderate sessions`.

### Task 10: Deploy and nightly workflows, and docs

**Files:**

- Create: `.github/workflows/api-deploy.yml`, `.github/workflows/nightly.yml`,
  `api/README.md`
- Modify: `CLAUDE.md`, `README.md`

- [ ] **Step 1:** `api-deploy.yml`: on push to `main` touching `api/`, `shared/`,
      `catalog/`, `scoring/config.json` or the lockfile, and on `workflow_dispatch`.
      Job `deploy-staging`, then `deploy-production` (needs it), each in a GitHub
      environment of the same name: install, `pnpm --filter @muninn/api bundle`,
      `wrangler d1 migrations apply <database> --remote` (with `--env staging` for
      staging), `wrangler deploy`, with the `CLOUDFLARE_API_TOKEN` secret and the
      `CLOUDFLARE_ACCOUNT_ID` variable given only to the wrangler steps.
- [ ] **Step 2:** `nightly.yml`: daily cron and `workflow_dispatch`, one job:
      `score releases`, `score export` (variable `MUNINN_API_URL`, secret
      `MUNINN_EXPORT_TOKEN`), `score build`, then `wrangler r2 object put --remote`
      for the four files into bucket `muninn-dataset` with their content types. The
      site rebuild joins in plan 4.
- [ ] **Step 3:** `api/README.md`: endpoints, headers, error codes, the rule constants,
      and what the app must sign (a fresh signature on every attempt, retries
      included), for plan 6. CLAUDE.md: the api part, its commands and the
      moderation commands. Run prose through humanizer.
- [ ] **Step 4:** Run `scripts/check-base.sh all` (actionlint, zizmor, markdownlint,
      typos). Expected: pass.
- [ ] **Step 5:** Commit `ci: deploy the API and publish the dataset nightly`.

### Task 11: Cloudflare and GitHub setup (maintainer)

Replaced by Plan 3b, Task 8 (`2026-12-10-muninn-api-intake.md`).

This task changes the maintainer's Cloudflare account and the repository's settings.
Stop and ask before each step; nothing here runs without their go-ahead.

- [ ] Move the account to Workers Paid ($5 a month).
- [ ] Create D1 databases `muninn` and `muninn-staging` and two KV namespaces; put
      their ids in `wrangler.jsonc`.
- [ ] Create R2 bucket `muninn-dataset` with public read access.
- [ ] Set the four Worker secrets in both environments, each a fresh random value.
- [ ] Add the `CLOUDFLARE_API_TOKEN` and `MUNINN_EXPORT_TOKEN` secrets, the
      `CLOUDFLARE_ACCOUNT_ID` and `MUNINN_API_URL` repository variables (the workflows
      skip until they're set), and the two environments on GitHub; run
      `apply-settings.sh` for the new required checks.
- [ ] Run the deploy workflow, then the nightly workflow once, and check that
      `catalog.json` is readable from the bucket's public address.
