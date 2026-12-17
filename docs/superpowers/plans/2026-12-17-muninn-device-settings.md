# Device Settings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Muninn reads the Thor's performance mode, fan setting and custom fan speed, and the CPU and GPU clock caps, records them with each session, and holds every run to the values read at the start.

**Architecture:** Pure Kotlin turns raw readings (AYN's system settings, ClusterTune's API replies, cpufreq and kgsl files) into a `DeviceSettings` value. A reader on the device gathers the raw readings: system settings directly, else through the Shizuku shell; clock caps from ClusterTune once the owner has allowed it, else from the files the shell user can read. The session view model reads on every `ReadDevice`, at Start and before each run. Start keeps what was read in `SessionInfo.read`, apart from what the owner picked, and a run won't start while a read value differs from the one read at Start. The shared contract gains two optional fields, and the published CSV three columns.

**Tech Stack:** Kotlin, Jetpack Compose, Shizuku user service, kotlinx.serialization; TypeScript and Zod in `shared/` and `scoring/`.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (The recording session, step 5; What a run stores).

## Global Constraints

- Android: minSdk 33, targetSdk 36. Detekt: `TooManyFunctions` threshold 11 per class, `LongMethod` 60, `MaxLineLength` 120. Kover floor 80% per part; Codecov patch target 90%.
- Device-only classes carry `@DeviceOnly` and are checked on the emulator or the Thor, not in unit tests. Keep them thin.
- The Shizuku shell service runs only commands on its allow-list, each matched exactly.
- Sessions and outbox entries saved before this change must still load: every new Kotlin field has a default.
- An app build without these fields must still pass the hourly check: the new contract fields are optional.
- The server is the authority on validation; the app checks the same rules early.
- Muninn calls ClusterTune's API only when the owner presses Use ClusterTune, or after ClusterTune has answered `ok`: a call without access opens ClusterTune's prompt over whatever is on screen. Reads happen only while Muninn is in front.
- Only caps from ClusterTune count as an underclock or hold a run. The shell's cpufreq and kgsl files move with heat and the performance mode, so caps read from them are recorded with `tuner: null` and never compared.
- Kotlin's submission JSON drops properties equal to their default (`encodeDefaults = false`). Nested classes the contract requires keys for (`ClockCaps`, `CpuCap`, `GpuCap`) have no defaults.
- Intake on staging checks with `main`'s schema, so a session carrying the new fields is refused until this branch merges. Don't submit from the new build before then.
- App and site copy goes through the humanizer skill; interface design through the impeccable skill.
- AYN's values, read on firmware Thor_V1.0.0.377: `performance_mode` 0 Standard, 1 Performance, 2 High performance; `fan_mode` 1 Quiet, 4 Smart, 5 Sport, 6 Custom; `fan_speed` the custom percentage. Any other value counts as unread.

## Review Focus

1. A session saved by the previous build (no `read`) loads, runs and submits, and nothing holds its runs: the owner picked its settings, and picks are never compared.
2. A submission from the previous build passes `submissionSchema`; one with a cap above its stock maximum fails it.
3. A reading that becomes unreadable mid-session (Shizuku stopped, ClusterTune uninstalled) is not a change and never blocks a run.
4. ClusterTune replies other than `ok` (`access_pending`, `access_denied`, a missing provider, malformed JSON) fall back to the shell's file readings without an error on screen.
5. A firmware value outside the table above leaves that setting for the owner to pick, rather than recording a wrong label.

---

### Task 1: Contract and published CSV

**Files:**

- Modify: `shared/src/runs/schema.ts`, `shared/src/index.ts`
- Test: `shared/src/runs/schema.test.ts`
- Modify: `scoring/src/publish.ts`
- Test: `scoring/src/publish.test.ts`

**Interfaces:**

- Produces: `clockCapsSchema`, type `ClockCaps`, and `underclocked(clocks: ClockCaps | null | undefined): boolean | null`, exported from `@muninn/shared`. Submission fields `fanSpeedPercent?: number | null` and `clocks?: ClockCaps | null`.

- [ ] **Step 1: Write the failing tests** in `schema.test.ts`:
  - `accepts a submission without fan speed or clocks` (the existing fixture, unchanged).
  - `accepts clock caps read from ClusterTune`: `clocks: { tuner: { app: "clustertune", profile: "Medium Underclock" }, cpu: [{ firstCore: 0, maxKhz: 1785600, stockMaxKhz: 2016000 }, { firstCore: 3, maxKhz: null, stockMaxKhz: 2803200 }], gpu: { maxHz: 550000000, stockMaxHz: 680000000 } }`, `fanSpeedPercent: 55`.
  - `accepts caps read from files`: `tuner: null`, `gpu: null`. Keep this object in a fixture the Android `SubmissionTest` encodes the same way (Task 5).
  - `refuses clock caps missing a key` (`tuner` left out).
  - `refuses a cap above its stock maximum` (CPU `maxKhz` 2100000 over 2016000; and GPU `maxHz` over `stockMaxHz`).
  - `refuses a fan speed outside 0 to 100` (101 and -1).
  - `underclocked` cases: with a tuner, any known max below stock is `true` and all known equal to stock is `false`; every max unknown, `tuner: null`, `null` clocks or `undefined` is `null`.
- [ ] **Step 2:** Run `pnpm --filter @muninn/shared test`. Expected: FAIL (`clocks` unknown key, `underclocked` not exported).
- [ ] **Step 3: Implement.** `cpuCapSchema = z.strictObject({ firstCore: z.int().min(0).max(15), maxKhz: z.int().positive().nullable(), stockMaxKhz: z.int().positive() })` refined so `maxKhz <= stockMaxKhz`; `gpuCapSchema` the same with `maxHz`/`stockMaxHz`; `clockCapsSchema = z.strictObject({ tuner: z.strictObject({ app: slug, profile: label }).nullable(), cpu: z.array(cpuCapSchema).min(1).max(8), gpu: gpuCapSchema.nullable() })`. Add to `submissionFields`: `fanSpeedPercent: z.int().min(0).max(100).nullable().optional()`, `clocks: clockCapsSchema.nullable().optional()`.
- [ ] **Step 4:** Run `scripts/check-shared.sh all`. Expected: PASS.
- [ ] **Step 5: Write the failing CSV test** in `publish.test.ts`: the header gains `performance_mode,fan_setting,underclocked` after `target_fps` (update the existing row assertions too); a session with a ClusterTune cap under stock writes `true`, one without `clocks` writes an empty cell.
- [ ] **Step 6:** Run `pnpm --filter @muninn/scoring test`. Expected: FAIL on the header.
- [ ] **Step 7: Implement** the three columns in `CSV_COLUMNS` and the row (`session.performanceMode`, `session.fanSetting`, `underclocked(session.clocks)`); `csvCell` takes `boolean` too.
- [ ] **Step 8:** Run `scripts/check-scoring.sh all` and `scripts/check-api.sh all`. Expected: PASS.
- [ ] **Step 9: Commit** `feat(shared): record fan speed and clock caps with each session` (include the spec change already on the branch).

### Task 2: Settings and caps from raw readings

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/DeviceSettings.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Setup.kt` (`FAN_SETTINGS`)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/session/DeviceSettingsTest.kt`
- Test resources: `android/app/src/test/resources/clustertune/tuning-get.json`, `device-get.json` (the `data` of the replies read from the maintainer's Thor on 2026-12-17)

**Interfaces:**

- Produces (all `@Serializable`, JSON names as in Task 1):
  - `data class DeviceSettings(val performanceMode: String? = null, val fanSetting: String? = null, val fanSpeedPercent: Int? = null, val clocks: ClockCaps? = null)`
  - `data class ClockCaps(val tuner: Tuner?, val cpu: List<CpuCap>, val gpu: GpuCap?)`, `data class Tuner(val app: String, val profile: String)`, `data class CpuCap(val firstCore: Int, val maxKhz: Long?, val stockMaxKhz: Long)`, `data class GpuCap(val maxHz: Long?, val stockMaxHz: Long)`: no defaults, so every key is sent
  - `fun thorSettings(performanceMode: String?, fanMode: String?, fanSpeed: String?): DeviceSettings` (raw strings as `settings get` prints them; `"null"`, blanks and unknown numbers give null fields; `fanSpeedPercent` only with Custom)
  - `fun clusterTuneCaps(tuning: String, device: String): ClockCaps?` (null on any parse failure or no CPU entries)
  - `fun sysfsCaps(cpu: List<Pair<String?, String?>>, cpuFirstCores: List<Int>, gpuMax: String?, gpuFrequencies: String?): ClockCaps?` (each pair is scaling max and cpuinfo max as `cat` printed them, error text included; a cluster with no readable stock max is left out; null when none is left)
  - `fun ClockCaps.underclocked(): Boolean?` (null without a tuner)
  - `enum class Setting { PERFORMANCE, FAN, FAN_SPEED, CPU, GPU }`, `data class SettingChange(val setting: Setting, val was: String, val now: String)`
  - `fun settingChanges(was: DeviceSettings, now: DeviceSettings): List<SettingChange>` (only fields known in both; caps only when both have a tuner; CPU compares by `firstCore`; the tuner profile counts under CPU)
  - `FAN_SETTINGS = listOf("Quiet", "Smart", "Sport", "Custom")`

- [ ] **Step 1: Write the failing tests:**
  - `readsAynsValues`: `thorSettings("2", "6", "55")` is `DeviceSettings("High performance", "Custom", 55)`; `thorSettings("0", "4", "100")` has no fan speed.
  - `leavesUnknownValuesUnread`: `thorSettings("7", "2", "x")` and `thorSettings("null", null, "")` have null performance and fan.
  - `readsClusterTunesCaps`: from the two resources, three CPU caps (first cores 0, 3, 7; max equals stock 2016000, 2803200, 3187200), GPU 680000000 of 680000000, tuner `clustertune` / `Stock`, and `underclocked()` false.
  - `marksAClusterBelowStockUnderclocked`: the tuning resource with core 7's `max_khz` set to 2592000 gives `underclocked()` true.
  - `fallsBackWhenClusterTuneRepliesBadly`: `clusterTuneCaps("{", device)` and `clusterTuneCaps(tuning, "{}")` are null.
  - `readsTheFilesTheShellCanRead`: policy0 `("cat: …: Permission denied", "2016000")`, policy3 `("2803200", "2803200")`, policy7 `("2592000", "3187200")`, GPU `"680000000"` with frequencies `"680000000 615000000 124800000"`: policy0's max is null, policy7 is under stock, GPU known.
  - `namesWhatChanged`: performance High performance to Standard, Custom 55 to Custom 70, and ClusterTune's core 7 2592000 to 3187200 give three changes in that order; an unknown value on either side gives none.
  - `ignoresCapsReadFromFiles`: the same CPU change with `tuner = null` on either side gives none.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*DeviceSettingsTest'` in `android/`. Expected: FAIL to compile.
- [ ] **Step 3: Implement** `DeviceSettings.kt`. ClusterTune's JSON: `tuning.profile.name`, `tuning.cpu[].id` and `.max_khz`, `tuning.gpu.max_hz`; `device.cpu[].id` and `.stock_max_khz`, `device.gpu.stock_max_hz`. Parse with the app's `Json { ignoreUnknownKeys = true }` into private surrogate classes.
- [ ] **Step 4:** Run the test. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): turn the Thor's raw settings and clock files into readings`.

### Task 3: The shell may read the settings and clock files

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/ShellCommand.kt`, `capture/ShellService.kt` (refusal text)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/ShellCommandTest.kt`

**Interfaces:**

- Produces: `internal fun systemSettingCommand(name: String): List<String>` (`settings get system <name>`), `internal val THOR_SETTING_NAMES = listOf("performance_mode", "fan_mode", "fan_speed")`, `internal val LIST_CPU_POLICIES = listOf("ls", "/sys/devices/system/cpu/cpufreq")`, `internal fun readFileCommand(path: String): List<String>` (`cat <path>`), `internal fun policyFile(policy: String, name: String): String`, `internal const val GPU_MAX_FILE = "/sys/class/kgsl/kgsl-3d0/max_gpuclk"`, `internal const val GPU_FREQUENCIES_FILE = "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies"`.

- [ ] **Step 1: Write the failing tests:** `allowsReadingTheThorsSettings` (each name in `THOR_SETTING_NAMES`), `allowsReadingClockCaps` (`LIST_CPU_POLICIES`; `cat` of `policy0/scaling_max_freq`, `policy7/cpuinfo_max_freq`, both GPU files), and `refusesAnythingElse`: `settings put system performance_mode 0`, `settings get secure android_id`, `cat /sys/devices/system/cpu/cpufreq/policy0/../../../../../data/x`, `cat /sys/devices/system/cpu/cpufreq/policy0/scaling_setspeed`, `ls /sys`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*ShellCommandTest'`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** A policy path matches `^/sys/devices/system/cpu/cpufreq/policy[0-9]{1,2}/(scaling_max_freq|cpuinfo_max_freq)$`; the two GPU files match exactly. The refusal says the service only runs SurfaceFlinger's two dumps and reads the Thor's settings and clock caps.
- [ ] **Step 4:** Run the test. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): let the shell service read settings and clock caps`.

### Task 4: Reading the device

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/device/ClusterTune.kt`, `device/SettingsReader.kt`, `device/AndroidClusterTune.kt` (`@DeviceOnly`)
- Modify: `device/DeviceFacts.kt`, `device/AndroidDeviceFacts.kt`, `app/Settings.kt`, `app/SharedPrefsSettings.kt`, `recording/Recorders.kt` (expose the `ShizukuShell` on `Parts` as `shell`), `AndroidManifest.xml`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/device/SettingsReaderTest.kt`, `app/FakeDeviceFacts.kt`, `app/InMemorySettings.kt`

**Interfaces:**

- Consumes: Task 2's parsers, Task 3's commands, `capture.Shell`.
- Produces:
  - `DeviceFacts.systemSetting(name: String): String?` (Settings.System read in the app's own process; null when missing or refused).
  - `const val CLUSTERTUNE_PACKAGE = "com.aure.clustertune"`; `data class ClusterTuneReply(val ok: Boolean, val code: String, val data: String?)`; `fun interface ClusterTuneApi { fun call(method: String): ClusterTuneReply? }` (null when the provider is missing).
  - `enum class ClusterTuneAccess { NOT_INSTALLED, NOT_ASKED, PENDING, DENIED, ALLOWED }`.
  - `data class Reading(val settings: DeviceSettings, val clusterTune: ClusterTuneAccess)`.
  - `fun interface SettingsReader { suspend fun read(askClusterTune: Boolean): Reading }`.
  - `enum class Source { ANDROID, SHELL, CLUSTERTUNE }`, `data class RawValue(val name: String, val value: String?, val source: Source?)` (source null when nothing could read it); `Reading.raw: List<RawValue>` for Debug info.
  - `class DeviceSettingsReader(facts: DeviceFacts, shell: Shell, clusterTune: ClusterTuneApi, settings: Settings) : SettingsReader` (blocking work on `Dispatchers.IO` via a constructor parameter `io`).
  - `Settings.clusterTuneAllowed: Boolean` (default false), in `SharedPrefsSettings` and the test `InMemorySettings`.
- Rules: each Thor setting comes from `facts.systemSetting`, else the shell, else stays unread. ClusterTune is called when installed and either `settings.clusterTuneAllowed` or `askClusterTune`. Both `tuning.get` and `device.get` replying `ok` sets `clusterTuneAllowed` and gives the caps; `access_pending` gives `PENDING`, `access_denied` `DENIED`, and either clears `clusterTuneAllowed`; caps then come from the shell's files. `ShellUnavailable` and `SecurityException` (the service's refusal) read as nothing.

- [ ] **Step 1: Write the failing tests** with `FakeDeviceFacts(settings = …)`, a fake `Shell` that answers from a map of commands, and a fake `ClusterTuneApi`:
  - `readsSettingsDirectlyFirst` (the shell is never asked).
  - `asksTheShellWhenAndroidRefuses`.
  - `readsCapsFromClusterTuneOnceAsked` (ALLOWED; tuner set).
  - `neverCallsClusterTuneBeforeTheOwnerAsks` (installed, not asked: zero calls, NOT_ASKED, caps from files).
  - `asksClusterTuneWhenTheOwnerDoes` (`read(askClusterTune = true)` makes one call per method; `access_pending` gives PENDING, file caps, and the next plain read makes no call).
  - `remembersClusterTuneOnceItAnswers` (an `ok` reply sets `clusterTuneAllowed`; the next plain read calls it).
  - `stopsCallingWhenClusterTuneRefuses` (allowed, then `access_denied`: DENIED, `clusterTuneAllowed` cleared).
  - `readsNothingWithoutShizuku` (the shell throws `ShellUnavailable`: settings from facts only, caps null).
  - `readsNothingTheServiceRefuses` (the shell throws `SecurityException`).
  - `saysWhereEachValueCameFrom` (`raw` names performance_mode from ANDROID, fan_speed from SHELL).
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*SettingsReaderTest'`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `AndroidClusterTune` calls `contentResolver.call(Uri.parse("content://com.aure.clustertune.api"), method, null, null)` and reads `ok`, `code` and `data` from the Bundle, catching `IllegalArgumentException` and `SecurityException` as a missing provider. Installed is `facts.installedVersion(listOf(CLUSTERTUNE_PACKAGE)) != null`. The manifest's `<queries>` gains `<package android:name="com.aure.clustertune" />`. `AndroidDeviceFacts.systemSetting` uses `Settings.System.getString` and returns null on `SecurityException`.
- [ ] **Step 4:** Run the test. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): read the Thor's settings and clock caps`.

### Task 5: Sessions carry what was read and hold runs to it

**Files:**

- Create: `app/ThorWatch.kt` (the reading and holding logic, so `SessionViewModel` stays under detekt's 11 functions)
- Modify: `session/Flow.kt` (`SessionInfo`), `session/Submission.kt`, `session/Start.kt`, `session/Edits.kt` (`sessionInfo`), `session/Setup.kt`, `app/SessionState.kt` (`SessionEnv`, `SessionState`, `SessionAction`, `checked()`), `app/SessionViewModel.kt`, `MainActivity.kt`
- Test: `session/SubmissionTest.kt`, `session/SetupTest.kt`, `session/SessionStoreTest.kt`, `submit/OutboxTest.kt`, `app/SessionViewModelTest.kt`

**Interfaces:**

- Consumes: `SettingsReader`, `Reading`, `DeviceSettings`, `settingChanges`.
- Produces:
  - `SessionInfo.read: DeviceSettings = DeviceSettings()`: what Start read, never the owner's picks. The submission's `fanSpeedPercent` and `clocks` come from it.
  - `TypedSubmission` and `RecordedSubmission` gain `fanSpeedPercent: Int? = null` and `clocks: ClockCaps? = null` (left out when null).
  - `SessionEnv.settings: SettingsReader` (required; the test helper builds one fake).
  - `SessionState.thor: Reading? = null` and `SessionState.changes: List<SettingChange> = emptyList()`.
  - `SessionAction.AskClusterTune` (reads with `askClusterTune = true`).
  - `fun Setup.withRead(read: DeviceSettings?): Setup` (read values replace the owner's picks; unread ones keep them), used by `checked()` and by Start.
  - `class ThorWatch(reader: SettingsReader)` with `suspend fun read(ask: Boolean = false): Reading` and `fun changes(session: Session?, reading: Reading): List<SettingChange>` (`settingChanges(session.info.read, reading.settings)`, empty without a session).
- Rules: `ReadDevice` and `AskClusterTune` read settings. `start()` reads again and stamps that reading, so it never uses a stale one. `flow()` reads again before `Ready`, `SkipWait` and `OpenPlayer`, and while `changes` isn't empty it stores them and leaves the session as it is.

- [ ] **Step 1: Write the failing tests:**
  - `SubmissionTest.sendsFanSpeedAndClocks` (file caps with `tuner` and `gpu` null still carry both keys as `null`) and `leavesThemOutWhenUnread` (neither key).
  - `SessionStoreTest.loadsASessionSavedBeforeSettingsWereRead` (no `read` key: `read` is empty) and `OutboxTest.loadsAnEntrySavedBeforeClockCaps`.
  - `SetupTest.readValuesNeedNoPick` (no `PickPerformance` or `PickFan` once read) and `unreadValuesStillNeedAPick`.
  - `SessionViewModelTest.startsWithWhatItReadAtStart` (the fake reading changes between `ReadDevice` and `Start`; the session has the second).
  - `keepsPicksOutOfWhatWasRead` (fan unread and picked: `info.fanSetting` is the pick, `info.read.fanSetting` null).
  - `holdsTheRunWhileASettingChanged` (after Start, change the fake reading; `Ready` leaves the step at Switch and `changes` names it; restore it; `Ready` moves to Playing).
  - `neverHoldsAPickedSetting` (fan picked, then readable and different: `Ready` moves on).
  - `asksClusterTuneOnlyWhenTheOwnerDoes`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `MainActivity` builds `DeviceSettingsReader` with `AndroidDeviceFacts`, `Recorders.get(applicationContext).shell`, `AndroidClusterTune` and the `SharedPrefsSettings` it already makes, and passes it in `SessionEnv`.
- [ ] **Step 4:** Run `scripts/check-android.sh test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): record what Muninn read and hold each run to it`.

### Task 6: Screens

**Files:**

- Modify: `ui/screens/SetupScreen.kt`, `ui/screens/SwitchScreen.kt`, `ui/screens/DebugScreen.kt` (and its debug lines builder), `app/RunCopy.kt` or a new `app/SettingsCopy.kt` for the copy, `DESIGN.md`
- Test: the copy's unit test (`app/SettingsCopyTest.kt`) and the debug lines' test

**Interfaces:**

- Consumes: `SessionState.thor`, `SessionState.changes`, `SessionAction.AskClusterTune`, `FAN_SETTINGS`.

Through the impeccable skill, in the established Splits Board world (DESIGN.md):

- Setup's Performance and Fan rows show a read value as a fact ("High performance", "Custom · 55%") with a note that Muninn read it from the Thor, and fall back to the segmented picker (Fan now has Quiet) when unread.
- A Clock caps row: the tuner's profile with each cluster's cap in GHz and the GPU's in MHz; without a tuner, that the caps came from Android and move with heat; or "Couldn't read". With ClusterTune installed and not allowed, the row offers "Use ClusterTune" (sends `AskClusterTune`). After `PENDING` it asks the owner to allow Muninn in ClusterTune and press it again; after `DENIED` it says the caps come from what Android lets Muninn read.
- The Switch step, when `changes` isn't empty, shows in place of the cooldown and Open: a message naming each change ("Performance mode is Standard now. This session runs in High performance."), and the run stays held until the settings match; Muninn rereads when it comes back to the front.
- Debug info gains a Thor settings section: each raw value and where it came from, the ClusterTune access state, and the caps.

- [ ] **Step 1: Write the failing copy tests** for the change message, the caps line (Stock; a profile with caps; unknown) and the debug lines.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3: Implement** the copy (through humanizer) and the screens (through impeccable), then verify on the `muninn-thor` emulator with `settings put system performance_mode 2` and `fan_mode 6` set by adb, and a change made mid-session.
- [ ] **Step 4:** Run `scripts/check-android.sh all`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): show what Muninn read and hold a run when it changes`.

### Task 7: Docs and a check on the Thor

**Files:**

- Modify: `CLAUDE.md`, `api/README.md` (if it lists submission fields)

- [ ] **Step 1:** CLAUDE.md: Record reads the settings and caps, the shell service's widened allow-list, ClusterTune's API and its prompt, and the adb `settings put` lines for the emulator.
- [ ] **Step 2:** Build the debug APK. With the maintainer's permission, install it on the Thor and read Debug info: whether `systemSetting` reads AYN's values directly or needs the shell, and the caps ClusterTune reports. Record the answer in CLAUDE.md. Don't submit a session from this build until the branch merges (staging's intake would refuse it).
- [ ] **Step 3:** Run `scripts/check-android.sh all`, `scripts/check-shared.sh all`, `scripts/check-scoring.sh all`. Expected: PASS.
- [ ] **Step 4: Commit** `docs: describe reading the Thor's settings and clock caps`.
