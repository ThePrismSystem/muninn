# Muninn typed sessions implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Thor owner can run a typed head-to-head session in the app: pick the player,
game and drivers, switch drivers in a shuffled order with a cooldown between runs, type
each driver's average FPS, 1% low and glitch answer, then sign and send the session and
follow its status.

**Architecture:** Pure Kotlin in a new `session/` package holds the setup rules, the
session flow as a reducer, and the submission JSON, which a shared fixture pins to
`submissionSchema`. A new `submit/` package signs with a keystore EC P-256 key, talks to
the API over `HttpURLConnection` and keeps an outbox of sessions on disk until the API has
them. `@DeviceOnly` adapters read the Android ID, SoC, RAM, battery temperature, installed
player versions and the stock driver version. A `SessionViewModel` runs the flow and the
outbox; Compose screens behind a new Record rail item render it from the approved comps.

**Tech Stack:** Kotlin 2.4, Jetpack Compose, kotlinx.serialization JSON,
kotlinx.coroutines, `java.security` with the AndroidKeyStore provider,
`java.util.zip.GZIPOutputStream`, `HttpURLConnection`, JDK `com.sun.net.httpserver` in
tests, JUnit 4 with kotlin-test. TypeScript side: Zod schemas in `shared/`, Vitest.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (The recording session,
Typed entry, What a run stores, Validation, Identity and abuse, Architecture). API contract:
`api/README.md`, `shared/src/api/schema.ts`, `shared/src/runs/schema.ts`,
`scoring/src/rules.ts`. Design: `DESIGN.md`, `PRODUCT.md`, `.impeccable/surfaces/android.md`,
comps `.impeccable/mocks/source/AppRecordSetup.dc.html`, `AppRecordBetween.dc.html`,
`AppRecordDone.dc.html`, `AppNoShizuku.dc.html` (rendered in `.impeccable/review/`).

## Global Constraints

- Phase 6 lands in two pull requests. This plan is 6a: typed sessions, identity, signing,
  submission and status. 6b adds recording: Shizuku frame capture, the floating overlay,
  the live screen and the bottom screen's split timer. Nothing here imports Shizuku.
- The session JSON matches `submissionSchema` exactly (strict objects, `entry: "typed"`,
  `renderer: "vulkan"`, driver `{ kind: "stock", version }` or `{ kind: "custom", source,
release }`, orders 0 to n - 1). `shared/fixtures/submission-typed.json` is the contract:
  the Kotlin encoder must produce it and the shared schema and scoring rules must accept it.
- API: debug builds use `https://muninn-api-staging.theprismsystem965.workers.dev`, release
  builds `https://muninn-api.theprismsystem965.workers.dev`, from `BuildConfig.API_URL`.
  `POST /v1/devices` with `{ androidId, publicKey, signedAt }`; `PUT /v1/sessions/<id>` with
  the gzipped JSON, no `Content-Encoding`; `GET /v1/sessions/<id>`. Each body is signed
  with SHA256withECDSA over its exact bytes; the DER signature goes base64 in
  `Muninn-Signature`, and uploads carry the device key in `Muninn-Device`. Every upload
  attempt stamps the current `deviceKey` and a fresh `signedAt` into the session, then
  signs; a session is stored as a draft with neither until it is sent.
- Free text the app sends (`gpu`, `androidBuild`, `playerVersion`, the stock version, the
  performance mode and fan) passes `label` in `shared/src/fields.ts`: 1 to 100 characters,
  no control or format characters, no spaces at either end. One cleaner,
  `publishable(text)`, does this for everything read from the device.
- "Store device identifiers only as a keyed hash. Never log or publish a raw device ID."
  The Android ID goes only into the registration body. The app stores the `deviceKey` the
  API returns, never the Android ID.
- Session rules the app checks early, mirroring `scoring/src/rules.ts`: two to 12 runs with
  at least two different drivers; average FPS at most 120; 1% low at most the average; an
  average of 0 only when the run is marked crashed; target FPS above 0 and at most 120; a
  player that renders with Vulkan and loads custom drivers; a native port's game is the
  port itself. `MAX_RUNS` is 12.
- Cooldown: before each driver after the first, wait until the battery temperature is at
  most the session's start temperature plus 1.0 °C, with "Skip the wait" always offered.
  Temperatures come from the battery (`ACTION_BATTERY_CHANGED`, `EXTRA_TEMPERATURE` in
  tenths of a degree).
- Performance modes are `Standard`, `Performance` and `High performance`; fan settings are
  `Smart`, `Sport` and `Custom`. They live in one Kotlin list each, flagged for the
  maintainer to confirm against the Thor's AYN menu.
- Sessions build against the live catalog (`LiveSource`), never the sample, since the API
  checks ids against the published catalog.
- Plan 5's rules hold: DESIGN.md's named rules, controller first with the blue focus
  state and a legend of live actions only, touch everywhere, sp text, System Back always
  works, dark only, no cards or progress bars or uppercase labels. Anything that decides
  lives in a tested class; composables and `@DeviceOnly` adapters hold no logic. Kover 80%
  of lines (Codecov's patch target is 90%); ktlint, detekt and Lint fail on any warning.
- All copy follows the humanizer rules: plain, sentence case, no em or en dashes.
- All visual work goes through the impeccable skill from the comps above, checked rendered
  on the `muninn-thor` emulator (top 960 x 540 dp, bottom 620 x 540 dp, and with the second
  display removed) before its task commits.
- Out of scope: Shizuku, recorded runs, the overlay, the live split timer (6b); background
  sending with WorkManager; changing results screens.

## Review Focus

1. The app is killed while the owner plays a run in the player: reopening Muninn returns
   to the same driver step with the temperatures already taken. Task 3 store test and
   Task 6 view model test.
2. No network, a 503 `over_budget` or a 429 at submit: the session stays on the Record
   screen as "Waiting to send", goes again on the next launch or "Send now", re-signed, and
   is never lost. Task 5 tests.
3. A device key the API no longer knows (`unknown_device` or `bad_signature`, as after a
   reinstall registered elsewhere): the app registers again once and retries once. Task 5
   test.
4. Typed numbers like `27,5`, an empty field, `0` without "Crashed", a 1% low above the
   average or `121`: an inline message and no way forward until fixed. Task 3 tests.
5. No live catalog yet (a debug build on the sample, first launch offline), a device that
   isn't a Thor, or a player that isn't installed: setup says why and Start stays off.
   Task 2 and Task 6 tests.

---

### Task 1: The submission format and its shared contract

**Files:**

- Create: `shared/fixtures/submission-typed.json`
- Modify: `shared/src/runs/schema.test.ts`, `scoring/src/rules.test.ts`
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Submission.kt`
- Modify: `android/app/build.gradle.kts` (test resources also read `../../shared/fixtures`)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/session/SubmissionTest.kt`

**Interfaces:**

- Produces: `@Serializable sealed interface DriverRef` with `StockDriver(version: String)`
  (`kind = "stock"`) and `CustomDriver(source: String, release: String)` (`kind =
"custom"`); `enum class Glitches { NONE, MINOR, MAJOR, CRASHED }` serialized as
  `none|minor|major|crashed`; `data class TypedRun(driver, order: Int, startTempC: Double,
endTempC: Double, glitches: Glitches, averageFps: Double, onePercentLowFps: Double?)`;
  `data class TypedSubmission(id, deviceKey, signedAt, thorModel, gpu, androidBuild,
console, player, playerVersion, game, targetFps: Double, performanceMode, fanSetting,
runs: List<TypedRun>)` whose JSON adds `renderer: "vulkan"` and `entry: "typed"`;
  `fun encodeSubmission(submission: TypedSubmission): String`; `const val MAX_RUNS = 12`;
  `fun driverId(ref: DriverRef): String` ("stock" or "source@release").

- [ ] **Step 1: Write the fixture and the TypeScript checks.** The fixture is a two-run
      typed session on ids in scoring's rule test catalog (`scoring/src/testing/submissions.ts`):
      thorModel `thor-pro`, gpu `Adreno 740`, console `switch`, player `eden-duo`, game
      `alpha-quest`, runs stock (`version: "V@0762.10"`, order 1, crashed false) and
      `k11mch1@v26.1.0` (order 0), with a 1% low on one run and `null` on the other, a
      lowercase UUID id and a 64-hex device key. Tests: `schema.test.ts` "accepts the app's
      typed session fixture" parses it with `submissionSchema`; `rules.test.ts` "finds no
      issues in the app's typed session fixture" runs `sessionIssues` against `testRules` and
      expects `[]`.
- [ ] **Step 2: Run** `pnpm --filter @muninn/shared exec vitest run src/runs` and
      `pnpm --filter @muninn/scoring exec vitest run src/rules.test.ts`. Expected: PASS (the
      fixture is data; if either fails, fix the fixture, not the schema).
- [ ] **Step 3: Write the failing Kotlin test.** `SubmissionTest`:
      `encodesTheSharedFixture` builds the fixture's session as `TypedSubmission` and asserts
      `Json.parseToJsonElement(encodeSubmission(it))` equals the fixture file's element (read
      as a test resource `submission-typed.json`); `namesDriversLikeTheSchema` asserts
      `driverId` gives `stock` and `k11mch1@v26.1.0`.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest --tests '*SubmissionTest'` in
      `android/`. Expected: FAIL, unresolved `TypedSubmission`.
- [ ] **Step 5: Implement `Submission.kt`.** kotlinx.serialization with
      `@JsonClassDiscriminator("kind")` on `DriverRef`; write `renderer` and `entry` as
      constant properties with `@EncodeDefault`, so nothing else can set them. Add the shared
      fixtures folder to the test resources next to the site's.
- [ ] **Step 6: Run** the test again. Expected: PASS.
- [ ] **Step 7: Commit** `feat(android): encode typed sessions to the shared schema`.

### Task 2: Setup rules

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Setup.kt`,
  `session/DeviceModel.kt`, `session/GameSearch.kt`
- Test: `session/SetupTest.kt`, `session/DeviceModelTest.kt`, `session/GameSearchTest.kt`
  (under `android/app/src/test/kotlin/io/github/theprismsystem/muninn/`)

**Interfaces:**

- Consumes: `Catalog`, `GpuGroup`, `detectGroup(socModel)` (Plan 5); `DriverRef`,
  `MAX_RUNS` (Task 1).
- Produces:
  - `fun detectModel(socModel: String, totalMemBytes: Long, models: List<ThorModel>): ThorModel?`:
    the group from `detectGroup`, then the model in that group whose `ramGb` is nearest
    `totalMemBytes / 1e9`; null when the chip isn't a Thor's.
  - `fun publishable(text: String): String`: control and format characters removed,
    trimmed, cut to 100 characters, trimmed again; `"unknown"` when that leaves nothing.
  - `fun stockDriverVersion(glVersion: String): String`: the `V@` token
    (`V@[0-9.]+`) when present, else `publishable(glVersion)`.
  - `fun recordablePlayers(catalog: Catalog): List<PlayerEntry>`: players with `vulkan` in
    `renderers` and non-null `customDrivers`, in catalog order; and
    `data class PlayerChoice(console: ConsoleEntry, player: PlayerEntry)` with
    `fun playerChoices(catalog: Catalog): List<PlayerChoice>`, one per console each
    recordable player runs (the setup's "Switch · Eden Duo" row), consoles in catalog order.
  - `fun searchGames(catalog: Catalog, console: String, player: PlayerEntry, query: String, limit: Int = 50): List<CatalogGame>`:
    a native port gets only its own game; an emulator gets the console's games that aren't
    native ports, matching every whitespace-separated query word case-insensitively,
    titles starting with the query first, then alphabetical.
  - `data class DriverChoice(ref: DriverRef, label: String)` and
    `fun driverChoices(catalog: Catalog, group: GpuGroup): List<DriverChoice>`: stock first
    (label "Stock", the ref `UNREAD_STOCK = StockDriver("")` until Start reads the
    version), then each source whose `gpuFamilies` holds the group's family (a private
    `GpuGroup.family`: 740 is `adreno-7xx`, 650 `adreno-6xx`), its releases newest
    `publishedAt` first as `CustomDriver(source.id, release.tag)`, labeled with
    `catalog.driverName(driverId(ref)).label` so setup names drivers as the results do.
  - `data class Setup(console: String?, player: String?, game: String?, renderer: Renderer
= VULKAN, drivers: List<DriverRef> = [], targetFps: Double? = null,
performanceMode: String? = null, fanSetting: String? = null)`, `enum class Renderer`.
  - `val PERFORMANCE_MODES` and `val FAN_SETTINGS` (Global Constraints values).
  - `sealed interface SetupIssue`: `NotAThor`, `NoCatalog`, `PickPlayer` (also when the player doesn't run the chosen console), `PickGame`,
    `OpenGl`, `NotInstalled(playerName)`, `TwoDrivers`, `TooManyDrivers`, `PickTarget`,
    `TargetRange`, `PickPerformance`, `PickFan`.
  - `fun setupIssues(setup: Setup, catalog: Catalog?, model: ThorModel?, installedVersion: String?): List<SetupIssue>`
    in that order; Start is on only when it is empty.
  - `fun runOrder(drivers: List<DriverRef>, random: Random): List<DriverRef>` (a shuffle)
    and `fun estimateMinutes(runs: Int): Int = runs * 3`.

- [ ] **Step 1: Write the failing tests.** Use the sample catalog from test resources.
  - `DeviceModelTest`: SM8550 with 7.6e9, 11.4e9 and 15.3e9 bytes gives `thor-base`,
    `thor-pro`, `thor-max`; SM8250 gives `thor-lite`; `"ranchu"` gives null.
    `publishable` cuts 150 characters to 100 and gives `unknown` for a zero-width space.
    `stockDriverVersion("OpenGL ES 3.2 V@0762.10 (GIT@abc, I1b2) (Date:01/01/24)")` is
    `V@0762.10`; `"OpenGL ES 3.0 SwiftShader 4.0.0.1"` stays whole; a string with a
    tab and a zero-width space loses both; `""` is `unknown`.
  - `GameSearchTest`: `tears` on switch/eden-duo finds `tears-of-the-kingdom`; `KINGDOM
tears` finds it too; a prefix match sorts before a mid-title match; peanuts-native gets
    only its own game; an emulator never gets a native port; `limit` caps the list.
  - `SetupTest`: `recordablePlayers` drops a player whose renderers are only `opengl` and
    one with `customDrivers: null`; `playerChoices` lists a player once per console it runs;
    `driverChoices` for Adreno 740 has no
    `whitebelyash-turnip-ci` (8xx only), starts with stock and orders releases newest
    first; each `SetupIssue` appears for its case and a complete setup has none;
    `TwoDrivers` for two refs that are the same driver; `TooManyDrivers` at 13;
    `TargetRange` for 0 and 121; `runOrder` with `Random(1)` is a permutation of its input.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*session*'`. Expected: FAIL,
      unresolved references.
- [ ] **Step 3: Implement** the three files to the signatures above.
- [ ] **Step 4: Run** the tests. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): add the session setup rules`.

### Task 3: The session flow and its store

**Files:**

- Create: `session/Flow.kt`, `session/Numbers.kt`, `session/SessionStore.kt`
- Create: `data/AtomicFiles.kt` (move `CacheFiles` out of `LiveSource.kt` unchanged, made
  `internal`, so the store and the outbox share it)
- Test: `session/FlowTest.kt`, `session/NumbersTest.kt`, `session/SessionStoreTest.kt`

**Interfaces:**

- Consumes: Task 1 types, Task 2 `Setup`, `runOrder`.
- Produces:
  - `fun parseFps(text: String): Double?`: the trimmed text must match
    `^\d+([.,]\d+)?$` (so `NaN`, `Infinity`, `1e2`, `0x1p4` and `30f` are null), with `,`
    read as the decimal mark and `sealed interface NumbersIssue`:
    `AverageMissing`, `AverageTooHigh`, `ZeroNotCrashed`, `LowAboveAverage`, `LowInvalid`,
    `PickGlitches`; `fun numbersIssues(average: String, low: String, glitches: Glitches?): List<NumbersIssue>`.
  - `@Serializable data class Session(id: String, setup: SessionInfo, order: List<DriverRef>,
startTempC: Double, runs: List<TypedRun>, step: Step)` where `SessionInfo` freezes the
    setup's console, player, game, target, performance mode, fan, thorModel, gpu,
    androidBuild and playerVersion at Start, and `sealed interface Step`: `Switch(index)`
    (switch steps and cooldown), `Playing(index, startTempC)`, `Done`, `Edit(index,
from: Step)` for "Change an answer".
  - `sealed interface FlowAction`: `Ready(tempC)` (Switch to Playing), `SkipWait(tempC)`
    (same, for "Skip the wait"), `Save(average, low, glitches, tempC)` (Playing or Edit to
    the next Switch or Done), `EndEarly`, `ChangeAnswer(index)`, `Back`.
  - `fun Session.after(action: FlowAction): Session`; `fun Session.isCool(tempC: Double):
Boolean` (at most `startTempC + 1.0`); `fun Session.coolTarget(): Double`;
    `fun Session.canEnd(): Boolean` (two or more runs with two different drivers);
    `fun Session.toSubmission(): TypedSubmission`, a draft whose `deviceKey` and
    `signedAt` are empty until the outbox stamps them.
  - `fun startSession(id: String, setup: Setup, info: SessionInfo, stockVersion: String, random: Random, tempC: Double): Session`
    (Switch(0) of the shuffled order, with `UNREAD_STOCK` replaced by
    `StockDriver(stockVersion)`).
  - `class SessionStore(dir: File)` with `load(): Session?` (null on a missing or
    unreadable file, which it deletes), `save(session)`, `clear()`.

- [ ] **Step 1: Write the failing tests.**
  - `NumbersTest`: `parseFps("27,5") == 27.5`, `" 30 "` is 30, `""`, `"abc"`, `"-1"`,
    `"NaN"`, `"Infinity"`, `"1e2"` and `"30f"` are null; `numbersIssues` gives `AverageMissing` for `""`, `AverageTooHigh` for
    `121`, `ZeroNotCrashed` for `0` with `MINOR` and nothing for `0` with `CRASHED`,
    `LowAboveAverage` for `30`/`31`, `LowInvalid` for low `x`, `PickGlitches` for null,
    and nothing for `27.8`/`""`/`NONE` (the low is optional).
  - `FlowTest`: a three-driver session goes Switch(0) to Playing(0) on `Ready`, `Save`
    records order 0 with the Playing start temperature and the Save end temperature, then
    Switch(1); after the third Save it is Done with orders 0, 1, 2; `Save` with issues
    changes nothing; `isCool` is true at start + 1.0 and false at start + 1.1;
    `EndEarly` after two runs is Done with those two and after one run does nothing
    (`canEnd` false); `ChangeAnswer(0)` from Done then `Save` replaces run 0's numbers and
    returns to Done with its temperatures kept; `Back` from Playing returns to Switch;
    `toSubmission` gives the Task 1 fixture's runs for the same inputs, with an empty
    `deviceKey` and `signedAt`; `startSession` stamps the stock version it is given into
    `UNREAD_STOCK`.
  - `SessionStoreTest` (a temp dir): save then load round-trips a session at
    `Playing(1)`; a truncated file loads as null and is deleted; `clear` removes it.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*session*'`. Expected: FAIL.
- [ ] **Step 3: Implement** to the signatures above, moving `CacheFiles` first (the
      existing `LiveSourceTest` must still pass).
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest`. Expected: PASS, all suites.
- [ ] **Step 5: Commit** `feat(android): run typed sessions as a resumable flow`.

### Task 4: Signing and the API client

**Files:**

- Create: `submit/Signer.kt` (interface and `KeystoreSigner`, `@DeviceOnly`),
  `submit/Upload.kt`, `submit/ApiClient.kt`
- Modify: `android/app/build.gradle.kts` (`buildConfig = true`; `API_URL` per build type)
- Test: `submit/UploadTest.kt`, `submit/ApiClientTest.kt`, and a test-only
  `submit/SoftwareSigner.kt` under `src/test`

**Interfaces:**

- Consumes: `TypedSubmission`, `encodeSubmission` (Task 1).
- Produces:
  - `interface Signer { fun publicKey(): ByteArray; fun sign(bytes: ByteArray): ByteArray; fun reset() }`
    (SubjectPublicKeyInfo bytes; DER SHA256withECDSA; `reset` makes a new key).
    `KeystoreSigner(alias = "muninn-device")` creates the key on first use with
    `KeyGenParameterSpec(PURPOSE_SIGN, secp256r1, DIGEST_SHA256)`.
  - `data class SignedBody(bytes: ByteArray, signature: String)` (base64 DER);
    `fun signedRegistration(androidId: String, signer: Signer, now: Instant): SignedBody`
    (compact JSON `{ androidId, publicKey, signedAt }`);
    `fun signedUpload(submission: TypedSubmission, deviceKey: String, signer: Signer, now: Instant): SignedBody`
    (stamps `deviceKey` and `signedAt = now`, JSON, then gzip, then signs the gzip bytes).
  - `sealed interface ApiResult<out T>`: `Ok(value)`, `Refused(status: Int, code: String,
message: String)` (the API's own JSON error), `Unreachable(reason: String)`. Any answer
    whose body isn't the API's JSON (a captive portal's 200 page, a Cloudflare 429 or 52x
    page) is `Unreachable`, whatever its status.
  - `class ApiClient(baseUrl: String, timeouts)` with
    `register(body: SignedBody): ApiResult<String>` (the device key, from 200 or 201),
    `upload(id: String, deviceKey: String, body: SignedBody): ApiResult<Received>`,
    `status(id: String): ApiResult<Received>`, where `data class Received(status: String,
issues: List<Issue>)` and `Issue(path, message)`.

- [ ] **Step 1: Write the failing tests.**
  - `UploadTest` with `SoftwareSigner` (a `KeyPairGenerator("EC")` secp256r1 key): the
    upload bytes gunzip to the submission's JSON with `signedAt` replaced by `now`;
    `Signature("SHA256withECDSA")` verifies the base64 signature over the gzip bytes with
    the signer's public key; the JSON carries the `deviceKey` passed in; two uploads a
    second apart carry different `signedAt`; the
    registration JSON has exactly `androidId`, `publicKey` (base64 of `publicKey()`) and
    `signedAt`.
  - `ApiClientTest` against a `com.sun.net.httpserver.HttpServer` on port 0 that records
    each request: `register` posts to `/v1/devices` with `Muninn-Signature` and the exact
    body bytes and returns the key from a 201 and from a 200; `upload` puts to
    `/v1/sessions/<id>` with `Muninn-Device`, `Muninn-Signature`, no `Content-Encoding`,
    and the gzip bytes, and reads `{ id, status: "pending" }` from a 202 and the current status
    from a 200 (a resend); `status` reads `issues` from a refused answer; a 429
    `{ error: "daily_limit", message }` is `Refused(429, "daily_limit", message)`; a 401
    `unknown_device` is `Refused(401, "unknown_device", ...)`; a 503 and a 200 whose bodies
    are HTML are `Unreachable`; a closed port is `Unreachable`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*submit*'`. Expected: FAIL.
- [ ] **Step 3: Implement.** `BuildConfig.API_URL` is the debug and release URLs from
      Global Constraints. The client never logs bodies or headers.
- [ ] **Step 4: Run** the tests. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): sign sessions and talk to the API`.

### Task 5: The outbox

**Files:**

- Create: `submit/Outbox.kt`, `submit/Identity.kt`, `submit/StatusText.kt`
- Test: `submit/OutboxTest.kt`, `submit/StatusTextTest.kt`

**Interfaces:**

- Consumes: Task 4 `Signer`, `ApiClient`-shaped calls, `signedUpload`,
  `signedRegistration`; Task 3 `AtomicFiles`; Task 1 `TypedSubmission`.
- Produces:
  - `interface Api` with `register`, `upload` and `status` as in `ApiClient` (which
    implements it), so tests use a fake.
  - `class Identity(files)`: `deviceKey(): String?`, `save(deviceKey)`, `clear()`.
  - `@Serializable data class Sent(submission: TypedSubmission, state: SentState,
updatedAt: String)` with `sealed interface SentState`: `Waiting(reason: WaitReason?)`,
    `Received(status: String, issues: List<Issue>)`, `Failed(code: String)`; `enum class
WaitReason { OFFLINE, BUSY, DAILY_LIMIT, NEW_DEVICES, CLOCK }`.
  - `class Outbox(dir: File, api: Api, signer: Signer, identity: Identity, androidId: () -> String, clock: Clock)`
    with `add(submission)`, `all(): List<Sent>` (newest first), `discard(id)`,
    `suspend`-free `sendWaiting()` and `refreshStatuses()` (callers run them on IO), each
    returning the new list.
  - `fun statusText(state: SentState): String` and `fun isFinal(state: SentState): Boolean`
    (`accepted`, `refused`, `hidden` and `Failed` are final).

  Sending rules: with no device key, register first (a `stale_signature` answer is
  `Waiting(CLOCK)`). An upload answered `unknown_device` or `bad_signature` clears the
  identity, calls `signer.reset()`, registers and retries once. `daily_limit` is
  `Waiting(DAILY_LIMIT)`, `registration_limit` is `Waiting(NEW_DEVICES)`, any other 429 and
  any 5xx (`rate_limited`, `over_budget`) are `Waiting(BUSY)`, `Unreachable` is
  `Waiting(OFFLINE)`; any other code is `Failed(code)`. The outbox stores drafts and stamps
  the device key and `signedAt` on every attempt. Status refresh asks only for `Received` sessions that
  aren't final.

  Status copy (exact): Waiting(null) "Waiting to send"; OFFLINE "Waiting to send. Muninn
  couldn't reach the server."; BUSY "Waiting to send. The server is busy, so Muninn tries
  again later."; DAILY_LIMIT "Waiting to send. This Thor has sent 20 sessions today.";
  NEW_DEVICES "Waiting to send. Too many new devices signed up from this network today.";
  CLOCK "Waiting to send. Check the Thor's date and time."; pending "Sent. Checked within
  the hour."; accepted "Counted. It's in the results after tonight's update."; held "Held
  for review, because it's far from other owners' results."; refused "Refused: " plus each
  issue's `path` and `message` joined with "; "; hidden "Hidden by the maintainer.";
  Failed "Couldn't be sent (`<code>`)."

- [ ] **Step 1: Write the failing tests** with a fake `Api` scripted per call and
      `SoftwareSigner`, in a temp dir.
  - `OutboxTest`: first send registers with the Android ID then uploads with the stored
    key stamped into the JSON; a second send doesn't register again; `unknown_device` then success resets the
    signer, registers once and ends `Received("pending")`; two `bad_signature` answers in
    a row end `Failed("bad_signature")` after one retry; each `Waiting` reason above for
    its answer; `Unreachable` keeps the session and a later send delivers it; each attempt
    signs with the clock's current time; `refreshStatuses` asks only non-final sessions and
    stores `issues`; a new `Outbox` on the same dir lists the same sessions; `discard`
    deletes one; the Android ID appears in no stored file.
  - `StatusTextTest`: each state gives its exact copy above; `isFinal` per state.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*submit*'`. Expected: FAIL.
- [ ] **Step 3: Implement.** One file per sent session (`outbox/<id>.json`) through
      `AtomicFiles`; the identity in `identity.json`.
- [ ] **Step 4: Run** the tests. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): keep sessions until the API has them`.

### Task 6: Device facts and the session view model

**Files:**

- Create: `device/DeviceFacts.kt` (interface), `device/AndroidDeviceFacts.kt`
  (`@DeviceOnly`), `app/SessionViewModel.kt`, `app/SessionState.kt`, `app/SessionHint.kt`
- Modify: `android/app/src/main/AndroidManifest.xml` (a `<queries>` intent for
  `MAIN`/`LAUNCHER`, so installed players are visible), `MainActivity.kt` (build the
  view model)
- Test: `app/SessionViewModelTest.kt`, `app/SessionHintTest.kt`

**Interfaces:**

- Consumes: Tasks 2, 3 and 5; `LiveSource` (Plan 5) for `cached()` and `refresh()`.
- Produces:
  - `interface DeviceFacts { androidId(); socModel(); totalMemBytes(); androidBuild();
batteryTempC(): Double; batteryPercent(): Int; installedVersion(packages: List<String>): String?;
glVersion(): String }`. `AndroidDeviceFacts` reads `Settings.Secure.ANDROID_ID`,
    `Build.SOC_MODEL`, `ActivityManager.MemoryInfo.totalMem`, `Build.DISPLAY`, the sticky
    battery intent, `PackageManager.getPackageInfo(...).versionName` (else
    `longVersionCode`), and `GL_VERSION` from a 1 x 1 pbuffer EGL context. Debug builds
    read the SoC from the `debug.muninn.soc` system property when it is set (the emulator
    reports `ranchu` and ignores `-prop ro.soc.model`); release builds never read it.
  - `data class SessionState(catalog: Catalog?, catalogFailure: Failure?, model: ThorModel?,
setup: Setup, issues: List<SetupIssue>, session: Session?, numbersIssues:
List<NumbersIssue>, tempC: Double, sent: List<Sent>, sending: Boolean)`.
  - `data class SessionEnv(random: Random, newId: () -> String, clock: Clock, io: CoroutineDispatcher)`
    and `class SessionViewModel(live: LiveSource, facts: DeviceFacts, store: SessionStore,
outbox: Outbox, env: SessionEnv)` (under detekt's `LongParameterList`). `live` is the
    same `LiveSource` instance `MuninnViewModel` uses, so its refresh lock covers both.
    The model's `gpu` comes from the catalog; `androidBuild` and `playerVersion` go through
    `publishable`; `Submit` adds `session.toSubmission()` (a draft) to the outbox.
    with `state: StateFlow<SessionState>` and `fun act(action: SessionAction)`:
    `Edit(setup)`, `Start`, `Flow(FlowAction)` (temperatures filled from `facts`),
    `Submit`, `Discard`, `SendNow`, `RetryCatalog`, `ReadTemp`.
  - `fun sessionHints(state: SessionState): List<Hint>` (Plan 5's `Hint`): only live actions, matching
    the comps (setup: A Toggle driver, B Back, Start Start session when no issues;
    switch: A Choose, Select End session when `canEnd`; done: A Submit, X Change an answer).

- [ ] **Step 1: Write the failing tests** with a fake `DeviceFacts`, a fake `Api`, the
      sample catalog served by a fake `LiveSource` reader, `StandardTestDispatcher`.
  - On start the view model loads the store's session, so a session saved at `Playing(1)`
    comes back at `Playing(1)` (Review Focus 1); it sends waiting sessions and refreshes
    statuses once.
  - With no cached catalog it refreshes the live source; a failure sets `catalogFailure`
    and `NoCatalog`, and `RetryCatalog` tries again (Review Focus 5).
  - `model` is null and `NotAThor` listed on a `ranchu` device; `NotInstalled` when
    `installedVersion` is null.
  - `Start` with issues does nothing; without issues it saves a session whose `SessionInfo`
    carries the detected model, `glVersion`'s stock version only when stock is in the
    order, the player version and the battery temperature as `startTempC`.
  - `Flow(Save)` with bad numbers sets `numbersIssues` and keeps the step; each flow
    action saves the session.
  - `Submit` adds the submission to the outbox, clears the store, sends, and lists it;
    `Discard` clears the store and adds nothing.
  - `SessionHintTest`: each legend above for its state, and no Start entry while issues
    remain.
  - `MuninnViewModelTest`: with a session in the store, the app opens on
    `[Consoles, Record]` (Review Focus 1); `initialState` takes `sessionInProgress`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*Session*'`. Expected: FAIL.
- [ ] **Step 3: Implement.** Wire it in `MainActivity` with `AndroidDeviceFacts`,
      `KeystoreSigner`, `ApiClient(BuildConfig.API_URL)` and stores in `noBackupFilesDir`.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): run sessions and the outbox from a view model`.

### Task 7: The Record screens

**Files:**

- Modify: `ui/components/Rail.kt`, `ui/components/RailItem.kt`, `ui/theme/MuninnIcons.kt`,
  `ui/screens/MuninnApp.kt`, `ui/screens/BottomScreen.kt`, `app/Keys.kt` (Start, Select
  and session keys while Record is open), `app/AppState.kt` and `app/Navigation.kt`
  (`Screen.Record`, `Action.RailRecord`), `res/values/strings.xml`
- Create: `ui/screens/RecordScreen.kt`, `ui/screens/SetupScreen.kt`,
  `ui/screens/SwitchScreen.kt`, `ui/screens/NumbersScreen.kt`, `ui/screens/DoneScreen.kt`,
  `ui/screens/SessionCompanion.kt`, `results/SessionSummary.kt`
- Test: `results/SessionSummaryTest.kt`, `app/MuninnViewModelTest.kt` additions,
  `app/KeysTest.kt` additions

**Interfaces:**

- Consumes: Task 6 `SessionState`, `SessionAction`, `sessionLegend`; Task 5 `statusText`;
  Plan 5 components (`Rail`, `TitleRow`, `Legend`, `SplitRow`, `Choices`, buttons, `Delta`).
- Produces: `fun runScore(average: Double, low: Double?, target: Double, weights: RunScoreWeights): Double`
  ported from `shared/src/scoring/score.ts` (with its average-only rule: when any typed
  run lacks a 1% low, every run scores on its average); `fun sessionSummary(session:
Session, catalog: Catalog, weights: RunScoreWeights): SessionSummary` with rows (driver
  label, average, 1% low, glitch label, delta as the score ratio minus one) ordered best
  score first, the reference (stock when in the session, else the lowest score, labeled
  "vs stock" or "vs slowest"), the best driver and its lead; crashed runs show "Crashed"
  and sit last with no delta. `fun sessionKeyAction(keyCode: Int, state: SessionState): SessionAction?`
  for Start, Select, X and B; `MainActivity` sends keys to it first while `Screen.Record`
  is on top, since `keyAction` returns null without results.

- [ ] **Step 1: Write the failing tests.** `SessionSummaryTest` (weights 0.5/0.5, target
      30): the comp's three runs (27.8/20.1, 26.7/18.8 minor, 24.3/17.1 stock) give +16.2% and
      +9.9% against stock with K11MCH1 best; with one 1% low missing they compare on averages
      (+14.4% and +9.9%); without stock the reference is the lowest score and its delta is 0;
      a crashed run sits last. `MuninnViewModelTest`: `RailRecord` opens `Screen.Record` and
      `RailResults` leaves it. `KeysTest`: Start and Select give session actions while Record
      is on top and nothing elsewhere, with or without results loaded.
- [ ] **Step 2: Run** them. Expected: FAIL.
- [ ] **Step 3: Implement the logic, then the screens through the impeccable skill**
      (read its craft floor first), building from the comps:
  - Record (AppNoShizuku's layout): the left panel says recording needs Shizuku and comes
    in the next update; the right panel is "Type results in instead" with "Start a typed
    session"; below, "Your sessions" lists each sent session (game, player, date,
    `statusText`) with "Send now" while any wait, and Discard on failed ones.
  - Setup (AppRecordSetup): player and game rows open pickers (players from
    `recordablePlayers`; games from `searchGames` with a search field), renderer, driver
    chips with "Add driver" (source, then release), target 30, 60 or Other, performance
    mode and fan, run order with `estimateMinutes`, and Start with the first issue's
    sentence beside it while any remain.
  - Switch (AppRecordBetween's top screen): `"Next: <driver>"`, the player's
    `customDrivers.steps` (stock: the player's steps with "choose the system driver"),
    `"Steps for <player> <writtenFor>."`, the run order, and the cooldown readout with
    "Ready when it's cool" and "Skip the wait" (the first driver has no wait).
  - Numbers: average FPS and 1% low fields (decimal keyboard), the four glitch answers
    from AppRecordBetween's bottom screen, each `NumbersIssue` as an inline sentence.
  - Done (AppRecordDone): the summary table, the fastest driver's lead in gold, "Typed
    sessions are marked unverified and count half as much as recorded ones.", a privacy line that is true: the session sends these numbers, the Thor model, its
    Android build, the player's version and the temperatures, and the server keeps a keyed
    hash of the device's ID, never the ID (run it through the humanizer), Submit and
    Discard (Discard asks once more).
  - Bottom screen while Record is on top: during setup, "Before you start" (player
    installed and its version, battery and temperature) and how to pick a spot; during a
    session, the runs so far as splits.
- [ ] **Step 4: Run** `scripts/check-android.sh all` and check every screen on the
      `muninn-thor` emulator at 100% and 130% font scale, with and without the second display.
      Expected: checks PASS; nothing clips, every control reachable by D-pad with focus shown.
- [ ] **Step 5: Commit** `feat(android): add the Record screens for typed sessions`.

### Task 8: End to end and records

**Files:**

- Modify: `CLAUDE.md` (the Record tab, staging submission, the emulator recipe below),
  `DESIGN.md` (new components), `android/README.md` if present

- [ ] **Step 1: Run a session against staging from the emulator.** Boot `muninn-thor` with
      `-memory 8192` and `adb shell setprop debug.muninn.soc SM8550`, so a debug build reads it
      as a Thor Base. Install a stub APK built and signed (`apksigner` with the debug keystore)
      in the job's temp dir with `aapt2`, whose package is the live catalog's Eden Duo package
      (manifest only, a launcher activity, versionName `1.4.1`). Run a two-driver typed
      session, submit, and confirm the Record screen shows "Sent. Checked within the hour."
      and `GET /v1/sessions/<id>` on staging answers `pending`.
- [ ] **Step 2: Update the records** and run `scripts/check-android.sh all`,
      `scripts/check-base.sh all`, and the shared and scoring checks. Expected: PASS.
- [ ] **Step 3: Commit** `docs: record typed sessions and how to try them`.
