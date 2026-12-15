# Frame capture Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The app can read a player's frame timestamps through Shizuku for a fixed time, turn them into the same metrics scoring computes, and encode a recorded session; Data > Debug info shows whether capture works on the owner's Thor.

**Architecture:** A new `capture/` package holds pure, tested code: SurfaceFlinger output parsing, layer choice, a frame recorder that merges overlapping polls, and the recorded metrics ported from `shared/src/scoring/metrics.ts`. Commands run through a `Shell` interface. On a device, a Shizuku user service runs as the shell user and executes only `dumpsys SurfaceFlinger --list` and `--latency <layer>`. `session/Submission.kt` gains the recorded submission, pinned to the shared schema by a fixture. The recording flow that uses all this (the overlay, the foreground service, warm-up and the live screens) is Plan 6c.

**Tech Stack:** Kotlin, kotlinx.coroutines (with `kotlinx-coroutines-test` virtual time), kotlinx.serialization, Shizuku API 13.1.5 (`dev.rikka.shizuku:api`, `dev.rikka.shizuku:provider`), AIDL. TypeScript side: Vitest in `shared/` and `scoring/`.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (The recording session, What a run stores, Architecture: Frame capture, Left to the builder: how the frame timestamps are polled and turned into metrics).

## Global Constraints

- "Frame capture through Shizuku only works on a real device. Keep it behind an interface so unit tests use a fake" (CLAUDE.md). Every class that touches Shizuku, Binder or a process is `@DeviceOnly` and holds no decisions.
- The Shizuku user service runs only `dumpsys SurfaceFlinger --list` and `dumpsys SurfaceFlinger --latency <layer>`, with arguments passed as a list, never through a shell string.
- Capture numbers mirror `scoring/src/rules.ts`: a capture is 60 seconds (`CAPTURE_SECONDS`), frame times are whole nanoseconds from the start of the capture, and they only go forward.
- Metrics mirror `shared/src/scoring/metrics.ts` exactly; `shared/fixtures/recorded-metrics.json` pins the two.
- The recorded submission matches `submissionSchema` (`entry: "recorded"`, `frameTimesNs` per run); `shared/fixtures/submission-recorded.json` pins the Kotlin encoder, the shared schema and the scoring rules together, as `submission-typed.json` does for typed sessions.
- Frame timestamps go only into submissions (the private R2 bucket). The debug report shows counts and rates, never timestamps.
- Plan 5 and 6a rules hold: anything that decides lives in a tested class; ktlint, detekt and Lint fail on any warning; Kover 80% of lines, Codecov patch 90%. Copy is plain, sentence case, no em or en dashes, through the humanizer skill.
- Out of scope (Plan 6c): the floating overlay, the foreground service, the 30-second warm-up, the live bottom screen, Record's Shizuku screen and permission prompt, and sending recorded sessions.

## Review Focus

- The newest row of a `--latency` dump can carry a present time of `9223372036854775807` (fence still pending) or 0. Those rows are skipped and the frame is picked up by a later poll. Pinned in Task 2 (`SurfaceFlingerTest`).
- A poll that comes too late: the dump is full and its oldest frame is newer than the last frame kept. The recorder counts a gap instead of silently stretching one frame over the missing time. Pinned in Task 3 (`FrameRecorderTest`) and Task 4 (`FrameCaptureTest`, slow polling).
- The game quits or the layer disappears mid-capture: `--latency` then prints only the refresh period. The capture keeps the frames it has and ends normally. Pinned in Task 4.
- Shizuku stops mid-capture or during the layer search (the binder dies, the bind times out): the capture ends with `Capture.ShizukuLost`, and Debug info says Shizuku stopped answering instead of crashing. Pinned in Task 4 and Task 8 (`CaptureProbeTest`).
- Anything other than the two allowed commands reaches the user service, including a layer name with a newline: refused. Pinned in Task 5 (`ShellCommandTest`).

---

### Task 1: Recorded metrics in Kotlin

**Files:**

- Create: `shared/fixtures/recorded-metrics.json`
- Modify: `shared/src/scoring/metrics.test.ts`
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/Metrics.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/MetricsTest.kt`

**Interfaces:**

- Produces: `data class RecordedMetrics(val averageFps: Double, val onePercentLowFps: Double, val stutters: Int, val durationS: Double)` and `fun recordedMetrics(frameTimesNs: List<Long>, targetFps: Double): RecordedMetrics?` in `capture/Metrics.kt`.

- [ ] **Step 1: Write the fixture and the failing tests**

Fixture frame times: 20 frames every 33,333,333 ns from 0 (0 to 633,333,327), then one frame 100,000,000 ns after the last, that timestamp once more, then 30 frames every 33,333,333 ns after it. Write `{ "targetFps": 30, "frameTimesNs": [...], "metrics": <recordedMetrics output> }`, computing `metrics` once with shared's `recordedMetrics` through `tsx`.

`metrics.test.ts`: "matches the fixture the app checks too": `expect(recordedMetrics(fixture.frameTimesNs, fixture.targetFps)).toEqual(fixture.metrics)`.

`MetricsTest.kt` (read the fixture with `fixture("recorded-metrics.json")` from `DataFormatTest.kt`):

- `matchesTheSharedFixture`: each double within 1e-9 of the fixture's, and `stutters` equal (1 for the fixture).
- `isNullWithFewerThanTwoDistinctTimes`: `recordedMetrics(emptyList(), 60.0)` and `recordedMetrics(listOf(5L, 5L), 60.0)` are null.
- `countsAStutterWhenAFrameTakesTwiceTheTargetInterval`: at 60 FPS, frames at 0, 16,666,667 and 56,666,667 ns give `stutters == 1`, and at 30 FPS the same frames give 0.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `pnpm --filter @muninn/shared test` (passes, since the fixture was computed from it) and, in `android/`, `./gradlew :app:testDebugUnitTest --tests '*capture.MetricsTest'`.
Expected: the Kotlin test doesn't compile, because `recordedMetrics` doesn't exist.

- [ ] **Step 3: Implement `recordedMetrics` as a direct port of `shared/src/scoring/metrics.ts`**

Same constants (`LOW_PERCENT = 1`, `STUTTER_FACTOR = 2`), same rules: repeated timestamps count as one frame, the 1% low walks the sorted intervals from the longest until they cover 1% of the span, and the result is null with no interval.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 commands.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add shared/fixtures/recorded-metrics.json shared/src/scoring/metrics.test.ts android/app/src
git commit -m "feat(android): compute recorded metrics like scoring does"
```

### Task 2: Reading SurfaceFlinger

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/SurfaceFlinger.kt`
- Create: `android/app/src/test/resources/surfaceflinger/{latency-camera.txt,latency-container.txt,list.txt}` (real output from the `muninn-thor` emulator, Android 13, with the camera preview running)
- Modify: `_typos.toml` (add `android/app/src/test/resources/surfaceflinger/` to `extend-exclude`: layer names carry hex ids such as `2ba8097`, which `typos` reads as misspellings)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/SurfaceFlingerTest.kt`

**Interfaces:**

- Produces: `data class Latency(val refreshPeriodNs: Long, val presentsNs: List<Long>, val full: Boolean)`; `fun parseLatency(dump: String): Latency?`; `fun candidateLayers(list: String, packages: List<String>): List<String>`; `fun busiestLayer(latencies: Map<String, Latency>, nowNs: Long): String?`.

`--latency` prints the refresh period, then one row per frame slot: desired present, actual present and frame ready, tab separated, in nanoseconds of `CLOCK_MONOTONIC`. Empty slots are `0 0 0`. A layer that doesn't exist prints only the period.

- [ ] **Step 1: Write the failing tests**

- `readsAPlayersFrames`: `parseLatency` of `latency-camera.txt` gives `refreshPeriodNs == 16_666_666`, 127 presents, ascending, the first `156_724_671_824` (the first row's second column), and `full == true`.
- `readsAnEmptyLayer`: `latency-container.txt` gives no presents and `full == false`; `"16666666\n"` alone (a missing layer) gives the same.
- `skipsFramesNotPresentedYet`: a dump with rows `1 0 1`, `2 9223372036854775807 2`, `3 30 3` and a cut-off last row `4\t40` gives presents `[30]`.
- `rejectsOutputThatIsntALatencyDump`: `parseLatency("")` and `parseLatency("Permission Denial")` are null.
- `findsThePlayersLayers`: `candidateLayers(list.txt, listOf("com.android.camera2"))` equals `["d7d6818 com.android.camera2/com.android.camera.CameraActivity#113", "com.android.camera2/com.android.camera.CameraActivity#120"]`, so `ActivityRecord{…}` and `ActivityRecordInputSink` rows drop out. A layer matches a package when its name contains `"<package>/"`. Rows starting `ActivityRecord`, `Background for ` or `Bounds for `, or containing `ActivityRecordInputSink` or `animation-leash`, are left out.
- `picksTheLayerThatDrewMostInTheLastSecond`: with `nowNs` 10 s, of a layer with 120 presents spread over the last second and one with 10, `busiestLayer` picks the first. A layer whose 127 presents all end 5 s before `nowNs` loses to one with 10 in the last second. With no present in the last second, or every latency empty, it returns null.

- [ ] **Step 2: Run the tests to verify they fail**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*capture.SurfaceFlingerTest'`
Expected: doesn't compile.

- [ ] **Step 3: Implement the four functions in `capture/SurfaceFlinger.kt`**

`full` is true when the dump has at least one row and no `0 0 0` row. Rows that aren't three integers are skipped. A present counts when the second column is above 0 and below `Long.MAX_VALUE`. `busiestLayer` counts each layer's presents in the second up to `nowNs`.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 command, then `typos` from the repository root.
Expected: PASS, and `typos` finds nothing.

- [ ] **Step 5: Commit**

```bash
git add _typos.toml android/app/src
git commit -m "feat(android): read frame times from SurfaceFlinger's output"
```

### Task 3: Merging polls into one capture

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/FrameRecorder.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/FrameRecorderTest.kt`

**Interfaces:**

- Consumes: Task 2's `Latency`.
- Produces: `class FrameRecorder(startNs: Long, durationNs: Long)` with `fun add(latency: Latency)`, `val gaps: Int` and `fun frameTimesNs(): List<Long>` (each present minus `startNs`, kept only for `startNs < present <= startNs + durationNs`).

- [ ] **Step 1: Write the failing tests**

- `keepsEachFrameOnceAcrossOverlappingPolls`: start 1,000, duration 1,000; adding presents `[900, 1100, 1200]` then `[1100, 1200, 1300]` gives `[100, 200, 300]`.
- `keepsOnlyTheCapturesTime`: presents `[1000, 1500, 2000, 2001]` give `[500, 1000]`.
- `countsAGapWhenAFullPollStartsAfterTheLastFrameKept`: after `[1100, 1200]` (not full), adding a full latency whose oldest present is 1,500 makes `gaps == 1`; adding a full one whose oldest is 1,200 or older doesn't.
- `doesNotCountAGapBeforeAnyFrame`: a first full latency starting after `startNs` leaves `gaps == 0`.

- [ ] **Step 2: Run the tests to verify they fail**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*capture.FrameRecorderTest'`
Expected: doesn't compile.

- [ ] **Step 3: Implement `FrameRecorder`**

Track the last present kept. A gap is a full latency whose oldest present is newer than the last kept one, once a frame has been kept.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 command.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app/src
git commit -m "feat(android): merge overlapping frame polls into one capture"
```

### Task 4: Capturing for a fixed time

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/FrameCapture.kt`
- Create: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/FakeGame.kt` (the fake shell below, `internal` so Task 8's tests use it too)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/FrameCaptureTest.kt`

**Interfaces:**

- Consumes: Tasks 2 and 3.
- Produces:
  - `fun interface Shell { suspend fun run(args: List<String>): String }`
  - `class ShellUnavailable(cause: Throwable? = null) : Exception(cause)`, which a `Shell` throws when it can't reach Shizuku
  - `sealed interface Capture { data class Frames(val frameTimesNs: List<Long>, val gaps: Int) : Capture; data object ShizukuLost : Capture }`
  - `class FrameCapture(shell: Shell, nanoTime: () -> Long, pollIntervalMs: Long = 250)` with:
    - `suspend fun findLayer(packages: List<String>): String?`, which runs `--list`, then `--latency` for each candidate, and returns `busiestLayer(latencies, nanoTime())`. It lets `ShellUnavailable` through
    - `suspend fun record(layer: String, durationNs: Long, onPoll: (List<Long>) -> Unit = {}): Capture`
  - `const val CAPTURE_SECONDS = 60`

The fake shell in this test models a game drawing at a fixed rate on the test's virtual clock. For `--latency <layer>`, it answers with the last 127 frames up to the current virtual time, as real `--latency` output (period line, tab-separated rows, padding rows of `0 0 0`). For `--list`, it answers with a fixed layer list. `nanoTime` reads `testScheduler.currentTime` scaled to nanoseconds.

- [ ] **Step 1: Write the failing tests**

- `capturesAMinuteAtSixtyFps`: recording 60 s of a 60 FPS game gives `Frames` with `gaps == 0`, 3,600 frames (within one), the first at most 16,666,667 ns and the last within 59.98 to 60 s. `recordedMetrics(frames, 60.0)?.averageFps` is within 0.1 of 60.
- `countsGapsWhenPollingFallsBehind`: with `pollIntervalMs = 3_000` at 60 FPS, the 127-frame window covers 2.1 s, so `gaps > 0`.
- `keepsTheFramesWhenTheLayerGoesAway`: the fake layer stops existing after 10 s, so its dump becomes the period line alone. `record` still returns `Frames` after the full 60 s, with the last frame before 10 s.
- `endsWithShizukuLostWhenTheShellFails`: the fake throws `ShellUnavailable` on the third call, and `record` returns `Capture.ShizukuLost`.
- `findsTheLayerThatIsDrawing`: with two candidate layers for the package, one drawing and one empty, `findLayer` returns the drawing one. With no candidate it returns null without running `--latency`.
- `reportsFramesAfterEachPoll`: `onPoll` is called after every poll with the frames kept so far, and their count never goes down.

- [ ] **Step 2: Run the tests to verify they fail**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*capture.FrameCaptureTest'`
Expected: doesn't compile.

- [ ] **Step 3: Implement `FrameCapture`**

`record` notes `startNs = nanoTime()`, then polls `--latency` every `pollIntervalMs` with `delay`, feeding a `FrameRecorder`. It stops after the first poll at or past `startNs + durationNs`, which catches the frames presented just before the end. A dump that `parseLatency` rejects counts as an empty `Latency`. `ShellUnavailable` from any call ends the capture with `ShizukuLost`; other exceptions propagate.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 command.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app/src
git commit -m "feat(android): capture a player's frames for a fixed time"
```

### Task 5: Shizuku

**Files:**

- Modify: `android/gradle/libs.versions.toml` (`shizuku = "13.1.5"`, libraries `shizuku-api` and `shizuku-provider`, group `dev.rikka.shizuku`)
- Modify: `android/app/build.gradle.kts` (both libraries; `buildFeatures { aidl = true }`; Kover excludes the generated `*.IShellService*` classes)
- Modify: `android/app/proguard-rules.pro` (keep `ShellService` and its no-argument constructor: Shizuku loads it by name from the APK)
- Modify: `android/app/src/main/AndroidManifest.xml` (the `rikka.shizuku.ShizukuProvider` with authority `${applicationId}.shizuku`, `multiprocess="false"`, `enabled="true"`, `exported="true"`, `permission="android.permission.INTERACT_ACROSS_USERS_FULL"`; and `<package android:name="moe.shizuku.privileged.api" />` in `<queries>`)
- Create: `android/app/src/main/aidl/io/github/theprismsystem/muninn/capture/IShellService.aidl`
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/ShellCommand.kt`, `ShizukuStatus.kt`
- Create (`@DeviceOnly`): `capture/ShellService.kt`, `capture/ShizukuShell.kt`, `capture/AndroidShizuku.kt`
- Test: `capture/ShellCommandTest.kt`, `capture/ShizukuStatusTest.kt`

**Interfaces:**

- Consumes: Task 4's `Shell` and `ShellUnavailable`.
- Produces:
  - `fun allowedCommand(args: List<String>): Boolean`
  - `enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, OUTDATED, NO_PERMISSION, READY }` and `fun shizukuStatus(installed: Boolean, running: Boolean, preV11: Boolean, permitted: () -> Boolean): ShizukuStatus` (`Shizuku.checkSelfPermission()` throws without a binder, so `permitted` is only asked last)
  - `@DeviceOnly class AndroidShizuku(context: Context)` with `fun status(): ShizukuStatus` and `fun requestPermission()`
  - `@DeviceOnly class ShizukuShell(context: Context) : Shell`, which keeps only `context.applicationContext`
- AIDL: `interface IShellService { String run(in String[] args) = 1; void destroy() = 16777114; }`. 16777114 is the transaction code Shizuku calls to stop a user service.

- [ ] **Step 1: Write the failing tests**

`ShellCommandTest`:

- `allowsListingLayers`: `["dumpsys", "SurfaceFlinger", "--list"]` is allowed.
- `allowsOneLayersLatency`: `["dumpsys", "SurfaceFlinger", "--latency", "d7d6818 com.example/com.example.Main#113"]` is allowed.
- `refusesEverythingElse`: an empty list, `["sh", "-c", "id"]`, `["dumpsys", "SurfaceFlinger"]`, `["dumpsys", "SurfaceFlinger", "--latency"]`, `["dumpsys", "SurfaceFlinger", "--latency", ""]`, `["dumpsys", "SurfaceFlinger", "--latency", "a\nb"]`, `["dumpsys", "SurfaceFlinger", "--latency", "a", "b"]` and `["dumpsys", "activity"]` are all refused.

`ShizukuStatusTest`: one test per branch, in order of precedence. Not installed wins over everything, then not running, then pre-v11 (`OUTDATED`), then no permission, then `READY`. `asksForPermissionLast`: `permitted` is never called for `NOT_INSTALLED`, `NOT_RUNNING` or `OUTDATED`.

- [ ] **Step 2: Run the tests to verify they fail**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*capture.ShellCommandTest' --tests '*capture.ShizukuStatusTest'`
Expected: doesn't compile.

- [ ] **Step 3: Implement**

`allowedCommand` and `shizukuStatus` as tested.

`ShellService` extends `IShellService.Stub` with a no-argument constructor. `run` refuses with `SecurityException` unless `allowedCommand`; otherwise it runs a `ProcessBuilder` with the args (stderr merged) and returns stdout. It reads stdout before waiting for the process, keeps at most 256 KiB (a binder reply can't carry much more), and waits at most 5 seconds. `destroy` calls `exitProcess(0)`.

`ShizukuShell` binds the service lazily: `Shizuku.bindUserService` with `UserServiceArgs(ComponentName(context, ShellService::class.java))`, `.daemon(false)`, `.processNameSuffix("capture")`, `.debuggable(BuildConfig.DEBUG)` and `.version(BuildConfig.VERSION_CODE)`. It waits up to 5 seconds for the connection, then calls `run` on `Dispatchers.IO`. These throw `ShellUnavailable`: a missing binder, a refused permission, a timeout, `RemoteException` or `DeadObjectException`.

`AndroidShizuku.status()` reads whether `moe.shizuku.privileged.api` is installed, `Shizuku.pingBinder()` (waiting up to 1 second for the binder after app start), `Shizuku.isPreV11()`, and passes `{ Shizuku.checkSelfPermission() == PERMISSION_GRANTED }`. `requestPermission()` calls `Shizuku.requestPermission(0)`.

- [ ] **Step 4: Run the checks**

Run: `scripts/check-android.sh all` from the repository root.
Expected: PASS. Lint accepts the provider and the AIDL, and Kover passes with the three `@DeviceOnly` classes excluded.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(android): run SurfaceFlinger commands through Shizuku"
```

### Task 6: The recorded submission

**Files:**

- Create: `shared/fixtures/submission-recorded.json`
- Modify: `shared/src/runs/schema.test.ts`, `scoring/src/rules.test.ts`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Submission.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/session/SubmissionTest.kt`

**Interfaces:**

- Produces: `data class RecordedRun(driver: DriverRef, order: Int, startTempC: Double, endTempC: Double, glitches: Glitches, frameTimesNs: List<Long>)`; `data class RecordedSubmission(...)` with the same fields as `TypedSubmission` and `runs: List<RecordedRun>`, encoding `renderer: "vulkan"` and `entry: "recorded"`; `fun encodeSubmission(submission: RecordedSubmission): String`.

- [ ] **Step 1: Write the fixture and the failing tests**

The fixture copies `submission-typed.json`'s session fields (a new `id`) and has two runs with the same drivers, orders, temperatures and glitch answers. Each run's `frameTimesNs` is one frame every 500,000,000 ns from 0 to 60,000,000,000: 121 frames, a 2 FPS capture that covers the 60 seconds.

- `schema.test.ts`: "accepts the recorded fixture the app encodes": `submissionSchema.safeParse(fixture).success` is true.
- `rules.test.ts`: "finds nothing wrong with the recorded fixture": `sessionIssues(fixture, testRules)` is `[]`.
- `SubmissionTest.kt`: `encodesTheRecordedFixture` builds the same `RecordedSubmission` in Kotlin and compares the normalized JSON with the fixture, like `encodesTheSharedFixture`.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `pnpm --filter @muninn/shared test`, `pnpm --filter @muninn/scoring test` and, in `android/`, `./gradlew :app:testDebugUnitTest --tests '*SubmissionTest'`
Expected: the TypeScript tests pass, since the schema already takes recorded sessions. That confirms the fixture. The Kotlin test doesn't compile.

- [ ] **Step 3: Implement `RecordedRun`, `RecordedSubmission` and the second `encodeSubmission`**

Update the file's header comment to name both fixtures.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 commands.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add shared scoring/src/rules.test.ts android/app/src
git commit -m "feat(android): encode recorded sessions"
```

### Task 7: The app on the bottom screen

Started on the second display, the app crashes: `bottomDisplay` sends the panel to display 0, and `Presentation.show()` throws `InvalidDisplayException` there (reproduced on the `muninn-thor` emulator with `am start --display 2`, `MainActivity.attachBottomScreen`). The Thor check in Task 8 runs Muninn on the bottom screen, so this comes first.

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/ScreenViews.kt` (`bottomDisplay`)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/app/ScreensTest.kt` (`BottomDisplayTest`)

**Interfaces:**

- Produces: `bottomDisplay(presentation, all, own)` keeps its signature and never returns the app's own display or the built-in one (`Display.DEFAULT_DISPLAY`, 0).

- [ ] **Step 1: Change the test**

In `picksAPresentationDisplayElseAnyOtherButNeverTheAppsOwn`, the two `own = 2` cases now expect `null`, with the comment "The app moved to the bottom screen: a Presentation can't show on the built-in display, so there's no panel." Add `assertEquals(3, bottomDisplay(presentation = emptyList(), all = listOf(0, 2, 3), own = 2))`.

- [ ] **Step 2: Run it to verify it fails**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*BottomDisplayTest'`
Expected: FAIL, expected null but was 0.

- [ ] **Step 3: Leave display 0 out of `bottomDisplay`'s choices, and update its KDoc**

- [ ] **Step 4: Verify**

Run: the Step 2 command. Then install the debug build on the emulator and run `adb shell am start --display 2 -n io.github.theprismsystem.muninn.debug/io.github.theprismsystem.muninn.MainActivity`.
Expected: PASS, and `adb logcat -d -b crash` stays empty with Muninn open on display 2.

- [ ] **Step 5: Commit**

```bash
git add android/app/src
git commit -m "fix(android): keep the bottom panel off the built-in display"
```

### Task 8: Frame capture in Debug info

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/CaptureProbe.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/DebugReport.kt` (a "Frame capture" section after Detection)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/ui/screens/DebugScreen.kt` (`DebugTools` gains `probeCapture: suspend (Catalog?, List<AppReport>) -> CaptureProbe`)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/MainActivity.kt` (wire `AndroidShizuku` and `ShizukuShell` in debug builds)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/device/AndroidDeviceFacts.kt` (`probeOverride`)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/app/CaptureProbeTest.kt`, `DebugReportTest.kt`

**Interfaces:**

- Consumes: Tasks 1, 4, 5 and 7.
- Produces:
  - `data class PlayerProbe(val name: String, val layer: String?, val averageFps: Double?, val gaps: Int = 0)`
  - `data class CaptureProbe(val status: ShizukuStatus, val players: List<PlayerProbe>, val lost: Boolean = false)`
  - `suspend fun probeCapture(status: ShizukuStatus, capture: FrameCapture, catalog: Catalog?, apps: List<AppReport>, extraPackage: String?): CaptureProbe`. It probes each catalog player with an installed package, then `extraPackage` (named by its package) when set; for a layer, it records 2 seconds and takes `recordedMetrics(frames, 60.0)?.averageFps` and the capture's gaps. `ShellUnavailable` from `findLayer`, or `ShizukuLost` from `record`, stops the probe with `lost = true`, keeping the players probed before it.
  - `fun probeOverride(): String?` on `AndroidDeviceFacts`: the package in the `debug.muninn.probe` system property, read only when the build reads `debug.muninn.soc` (debug builds), so the probe can be pointed at any app on an emulator or a Thor.
  - `fun captureLines(probe: CaptureProbe?): List<DebugLine>`
  - `debugSections(build, device, app, sessions, capture: CaptureProbe?)`

Copy, through the humanizer skill:

| `ShizukuStatus` | "Shizuku" line                      |
| --------------- | ----------------------------------- |
| `NOT_INSTALLED` | "Not installed"                     |
| `NOT_RUNNING`   | "Installed, not running"            |
| `OUTDATED`      | "Too old for Muninn, update it"     |
| `NO_PERMISSION` | "Running, Muninn isn't allowed yet" |
| `READY`         | "Ready"                             |

| Player probe              | Its line's value                                  |
| ------------------------- | ------------------------------------------------- |
| Layer and a rate, no gaps | "<layer>, <fps> fps over 2 s" (one decimal)       |
| Layer and a rate, gaps    | "<layer>, <fps> fps over 2 s, some frames missed" |
| Layer, no rate            | "<layer>, too few frames to measure"              |
| No layer                  | "No layer drawing now"                            |

With no player probed and Shizuku ready: "None of the catalog's players is installed". `lost` adds a last line, "Probe": "Shizuku stopped answering". A null probe gives "Not checked".

- [ ] **Step 1: Write the failing tests**

`CaptureProbeTest` uses `FakeGame` from Task 4:

- `probesOnlyInstalledPlayersWhenReady`: two catalog players, one installed and drawing at 60 FPS. The probe lists only that one, with its layer and an `averageFps` within 0.5 of 60.
- `skipsTheShellUnlessShizukuIsReady`: with `NOT_RUNNING`, the probe has no players and the fake shell sees no call.
- `saysWhenAnInstalledPlayerIsNotDrawing`: the installed player has no candidate layer, so its probe has `layer == null` and `averageFps == null`.
- `saysWhenShizukuStopsWhileFindingALayer`: the fake throws `ShellUnavailable` on its first call; the probe returns with `lost == true` and no players.
- `keepsWhatItProbedWhenShizukuStopsWhileRecording`: two installed players; the fake throws during the second one's recording. The probe has `lost == true` and the first player's line.
- `probesTheExtraPackageToo`: with no installed catalog player and `extraPackage = "com.android.camera2"` drawing, the probe lists one player named "com.android.camera2".

`DebugReportTest`:

- `listsTheSectionsInOrder` (update): "Frame capture" comes second, after "Detection".
- `wordsEachShizukuStatus`: one assertion per row of the first table.
- `wordsEachPlayerProbe`: one assertion per row of the second table.
- `saysWhenShizukuStopped`: `lost` gives the "Probe" line.
- `listsEachProbedPlayer`: "Eden Duo" with layer "SurfaceView[dev.igawa6.edenduo/x](BLAST)#12" at 59.94 gives the value "SurfaceView[dev.igawa6.edenduo/x](BLAST)#12, 59.9 fps over 2 s".
- `saysNotCheckedWithoutAProbe`.

- [ ] **Step 2: Run the tests to verify they fail**

Run, in `android/`: `./gradlew :app:testDebugUnitTest --tests '*CaptureProbeTest' --tests '*DebugReportTest'`
Expected: doesn't compile.

- [ ] **Step 3: Implement**

`probeCapture` and `captureLines` as tested. `probeOverride` mirrors `socOverride`. The Debug screen calls `tools.probeCapture` inside the same `produceState` that reads the device, on `Dispatchers.IO`. `MainActivity`'s `debugTools()` builds it from `AndroidShizuku(applicationContext)` and `FrameCapture(ShizukuShell(this), System::nanoTime)`, calling `requestPermission()` first when the status is `NO_PERMISSION`. `System.nanoTime()` and SurfaceFlinger's timestamps are both `CLOCK_MONOTONIC`.

- [ ] **Step 4: Run the checks, then try it on the emulator**

Run: `scripts/check-android.sh all`
Expected: PASS.

On the `muninn-thor` emulator:

1. Install Shizuku (the latest `.apk` from `gh release download -R RikkaApps/Shizuku`, into a new empty directory).
2. Start it with `adb shell "$(adb shell pm path moe.shizuku.privileged.api | sed 's/package://;s/base.apk//' | tr -d '\r')lib/x86_64/libshizuku.so"`.
3. Install the debug build, run `adb shell setprop debug.muninn.probe com.android.camera2`, and open the camera preview on display 0.
4. Start Muninn on the second display (id 2 on this AVD) with `adb shell am start --display 2 -n io.github.theprismsystem.muninn.debug/io.github.theprismsystem.muninn.MainActivity`.
5. Open Data > Debug info and allow Muninn in Shizuku's prompt, then reopen Debug info.

Expected: Frame capture shows "Shizuku: Ready" and a "com.android.camera2" line naming the camera's layer at the preview's frame rate (about 30 fps on the emulator). A capture of a real game needs the maintainer's Thor: the game on the top screen and Muninn on the bottom one.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(android): probe frame capture in Debug info"
```

### Task 9: Docs

**Files:**

- Modify: `CLAUDE.md` (the Android paragraph: the `capture/` package, Debug info's Frame capture section, and running Shizuku on the emulator)
- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` (Architecture, Frame capture: how it polls)

- [ ] **Step 1: Update the docs**

`CLAUDE.md`:

- Debug info also has Frame capture: whether Shizuku is ready, and for each installed catalog player the layer it draws to and its frame rate over 2 seconds. In debug builds, `adb shell setprop debug.muninn.probe <package>` adds any app to the probe.
- The steps from Task 8 Step 4 for starting Shizuku on the emulator.
- Muninn started on the second display shows no bottom panel, since a `Presentation` can't use the built-in display.

Spec, Frame capture: the user service runs only `dumpsys SurfaceFlinger --list` and `--latency <layer>`. The app picks the player's layer that drew most in the last second, polls its latency every 250 ms and keeps each actual present time once. Each poll returns the last 127 frames, so a poll that falls behind shows up as a gap rather than a long frame. A run whose capture has a gap is recorded again instead of being sent (Plan 6c).

Run the new prose through the humanizer skill.

- [ ] **Step 2: Check and commit**

Run: `scripts/check-base.sh all`
Expected: PASS.

```bash
git add CLAUDE.md docs/superpowers/specs/2026-12-10-muninn-design.md
git commit -m "docs: describe frame capture"
```
