# Recorded sessions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An owner with Shizuku running records a head-to-head session: for each driver Muninn opens the player, the owner starts a 30-second warm-up from a bar over the game, Muninn captures a minute of frame times while the bottom screen shows a live split timer, then comes back with the glitch question, and the finished session is signed and sent like a typed one.

**Architecture:** The decisions stay in tested plain Kotlin. `capture/RunRecorder` sequences one run (find the game's layer, warm up, capture) over Plan 6b's `FrameCapture`, and `session/` gains recorded runs, a `Captured` step and the actions after it. `SessionViewModel` arms and disarms runs through a `RunControl` interface. On a device, one recorder lives for the process; a foreground service owns two overlay windows (the bar on the top screen, the live panel on the bottom one), and the recorder brings Muninn back when the capture ends. Typed sessions keep working, and session and outbox files written by Plan 6a still load.

**Tech Stack:** Kotlin, Jetpack Compose, kotlinx.coroutines (`kotlinx-coroutines-test` virtual time), kotlinx.serialization, `androidx.lifecycle:lifecycle-service`, Shizuku API 13.1.5, Android overlay windows (`TYPE_APPLICATION_OVERLAY`) and a `specialUse` foreground service.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (The recording session, What a run stores, Validation, Architecture: Frame capture). Design context: `PRODUCT.md`, `DESIGN.md`, `.impeccable/surfaces/android.md`.

## Design

Shaped with the impeccable skill, Operate mode, inside the established Splits Board world. The maintainer chose two things for this plan: the live panel shows on the bottom screen for every player, dual-screen ones included, for the 90 seconds of warm-up and capture; and Muninn comes back to the top screen on its own when the capture ends.

- **Record home.** The left column is the recording path and ends in the primary button; the right column keeps "Type results in" with a tonal "Start a typed session" (as in the approved comp `app-no-shizuku.png`). The left column shows the first thing missing: Shizuku not installed, not running, too old, Muninn not allowed, or Muninn not allowed to draw over other apps. Each has "Check again" beside its button. When all is ready it offers "Start a session". "Your sessions" stays below in every state.
- **Switch screen.** Same steps and cooldown. When the device is cool, the primary button reads "Open {player}": it arms the run and opens the player on the top screen. Recording a driver again comes back here too, with the cooldown and a heading that says so.
- **The bar.** A pill at the top right of the top screen over the game, touch only and never focusable, so the game keeps the controller. Armed: the driver and "Start warm-up". Warming up and recording: a blue dot (blue means where you are), the label, a mono clock in whole seconds, and "Stop". Blocked: what's wrong and "Try again". It changes at most once a second.
- **The live panel.** The bottom screen during the search, the warm-up and the capture, display only: game and player with the target, the session's splits with the current driver as the blue row ("warming up", then "27.6 fps so far"), the clock in large mono digits (the warm-up counts down to zero, the capture counts up to 1:00, tenths shown), a caption, and the status line with the temperatures. As in `app-record-live.png`, the clock stays chalk white. Live deltas against stock are out of scope.
- **Muninn in front.** Neither overlay covers Muninn: while Muninn's activity is started, the bar hides if Muninn is on the top screen and the panel hides in either case (Muninn's own bottom panel or screen is there).
- **After a capture.** A complete capture opens "How did {driver} look?" on the top screen: the four answer cards on the left, the measured average as the readout on the right with the 1% low and frame count, and "Save answer". A capture that didn't cover the minute, had gaps or lost Shizuku opens a screen naming the cause, with the time recorded as the readout, "Record it again" (primary) and "It crashed".
- **Coming back mid-run.** If the owner switches back to Muninn while a run is armed or going, Record says so and offers "Open {player}" and "Back to the steps".

## Global Constraints

- Spec values: "A 30-second warm-up comes first"; "The app captures 60 seconds of frame timings"; "Before the next driver, the app waits until the device has cooled to within 1 °C of its temperature at the start of the session"; "A recorded run must cover 60 seconds". The app mirrors the server's coverage rule (`scoring/src/rules.ts`: first frame within 1 s of the start, last between 59 and 61 s) only to warn early; the server stays the authority.
- A recorded run that didn't cover the minute is only ever sent as crashed, and its answer can't be changed later.
- The bar and the panel never take focus or keys (`FLAG_NOT_FOCUSABLE`; the panel is also `FLAG_NOT_TOUCHABLE`). The bar's buttons are touch targets of at least 48 dp.
- Frame times live only in the session file, the outbox and the submission. They are never logged or shown; screens show counts, durations and rates.
- New permissions: `SYSTEM_ALERT_WINDOW` (the owner grants it in Android's settings from Record), `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`. No notification permission prompt; on Android 13 the service runs without it.
- Session files and outbox files written by Plan 6a keep loading: a run without `frameTimesNs` is typed, a submission without `entry` is typed.
- Every task compiles and passes `scripts/check-android.sh test` on its own; a screen a task can't reach yet gets a placeholder branch that a later task replaces.
- Plan 5, 6a and 6b rules hold: decisions live in tested classes outside `ui/`; Android-only adapters are `@DeviceOnly` and decide nothing; ktlint, detekt (11 functions per file or class, 2 returns, 2 throws, 6 constructor parameters, 120 columns) and Lint fail on any warning; Kover 80% of lines, Codecov patch 90%. Copy is plain, sentence case, no em or en dashes, and has been through the humanizer (the copy below already has). Visual work goes through the impeccable skill.
- Out of scope: live deltas on the panel, capturing a real game (the maintainer checks on the Thor), and 6b's deferred minors.

## Review Focus

- Android kills Muninn, or the owner swipes it away, while a run is armed: the session file still says Playing, and on return Record offers "Open {player}", which arms the run again. Pinned in Task 6 (`opensThePlayerAgainAfterMuninnWasClosed`).
- The owner switches back to Muninn during the warm-up and taps "Open {player}": the run keeps going instead of restarting. Pinned in Task 4 (`armingTheSameRunAgainKeepsItGoing`).
- A capture that is short, has gaps or lost Shizuku never becomes a measured run, then or later. Pinned in Task 3 (`answerOnAnIncompleteCaptureChangesNothing`, `aCrashedRecordedRunCantBeChanged`).
- The game crashes during the warm-up: the search at the end of the warm-up finds no layer and the bar asks to try again, instead of capturing an empty minute. Pinned in Task 4 (`blocksWhenTheGameStopsDuringTheWarmUp`).
- A typed session or an outbox entry saved by Plan 6a: both still load after the update. Pinned in Task 1 (`readsATypedSessionSavedBeforeRecordedRuns`, `readsAnOutboxEntryFromBeforeRecordedSessions`).

---

### Task 1: Runs and submissions of both kinds

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Submission.kt`, `session/Flow.kt`, `session/Start.kt`
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/RunNumbers.kt`
- Modify: `submit/Sent.kt`, `submit/Outbox.kt`, `submit/Sender.kt`, `submit/SignedBody.kt`, `app/RecordViews.kt`, `results/SessionSummary.kt`, `app/DebugReport.kt`, `ui/screens/NumbersScreen.kt`
- Test: `session/SubmissionTest.kt`, `session/SessionStoreTest.kt`, `submit/OutboxTest.kt`, `app/RecordViewsTest.kt`, `results/SessionSummaryTest.kt`

**Interfaces:**

- Produces, in `session/Submission.kt`:
  - `@Serializable(with = RunSerializer::class) sealed interface Run { val driver: DriverRef; val order: Int; val startTempC: Double; val endTempC: Double; val glitches: Glitches }`, implemented by `TypedRun` and `RecordedRun` (fields unchanged).
  - `object RunSerializer : KSerializer<Run>`: reads a `RecordedRun` when the JSON object has `frameTimesNs`, otherwise a `TypedRun`; writes each with its own generated serializer, chosen by `when`, without reflection.
  - `@Serializable(with = SubmissionSerializer::class) sealed interface Submission { val id: String; val player: String; val game: String; fun stamped(deviceKey: String, signedAt: String): Submission }`, implemented by `TypedSubmission` and `RecordedSubmission`. `SubmissionSerializer` picks by the `entry` field (typed when it's missing) and writes by `when`.
  - `fun encodeSubmission(submission: Submission): String`, replacing the two overloads.
- Produces, in `session/Flow.kt`: `@Serializable enum class Entry { @SerialName("typed") TYPED, @SerialName("recorded") RECORDED }`; `Session` gains `val entry: Entry = Entry.TYPED` (last parameter) and its `runs` become `List<Run>`.
- Produces, in `session/Start.kt`: `fun Session.toSubmission(): Submission` (a `RecordedSubmission` of the `RecordedRun`s when `entry == RECORDED`); `startSession(..., tempC: Double, entry: Entry = Entry.TYPED)`.
- Produces, in `session/RunNumbers.kt`: `data class RunNumbers(val averageFps: Double, val onePercentLowFps: Double?)` and `fun Run.numbers(targetFps: Double): RunNumbers?`: a typed run's own numbers; a recorded run's from `recordedMetrics`, or null with fewer than two distinct frame times.
- `Sent.submission`, `Outbox.add`, `Sender.send` and `signedUpload` take `Submission`.
- `sessionSummary` follows `shared/src/scoring/score.ts`: only a typed session compares on averages when a run lacks a 1% low, and a run without numbers scores nothing and shows `n/a` (as `formatNumber` shows null).

- [ ] **Step 1: Write the failing tests**

- `SubmissionTest.encodesARecordedSessionLikeTheFixture`: build a `Session` with `entry = RECORDED` from `shared/fixtures/submission-recorded.json` (its info fields, order and runs, step `Done`); `encodeSubmission(session.toSubmission().stamped(<fixture deviceKey>, <fixture signedAt>))` parses to the same `JsonElement` as the fixture.
- `SubmissionTest.encodesATypedSessionAsBefore`: the same through `submission-typed.json` with a typed session.
- `SessionStoreTest.readsATypedSessionSavedBeforeRecordedRuns`: a `session.json` written as Plan 6a wrote it (no `entry`, a run with `averageFps` and no `frameTimesNs`, step `{"type":"done"}`) loads with `entry == TYPED` and one `TypedRun`.
- `SessionStoreTest.keepsARecordedSession`: a recorded session with one `RecordedRun` saves and loads equal.
- `OutboxTest.readsAnOutboxEntryFromBeforeRecordedSessions`: a stored `<id>.json` holding a `Sent` with a typed submission as 6a wrote it loads, and `all()` lists it.
- `OutboxTest.sendsARecordedSession`: `add` a `RecordedSubmission`, `sendWaiting()`; the upload body gunzips to JSON with `"entry":"recorded"` and the run's `frameTimesNs`.
- `RecordViewsTest.measuresARecordedRunFromItsFrames`: a recorded session (target 30) whose run has 1,801 frames every 33,333,333 ns shows `"30.0 fps · low 30.0"` for it in `runLines`; a crashed recorded run shows `"Crashed"`.
- `SessionSummaryTest.summarizesRecordedRuns`: at target 60, recorded runs at 30 and 45 fps give rows with averages `"30.0"` and `"45.0"`, and the 45 fps driver is best; a third recorded run, crashed with no frames, shows `n/a` and doesn't make the others compare on averages only.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*SubmissionTest' --tests '*SessionStoreTest' --tests '*OutboxTest' --tests '*RecordViewsTest' --tests '*SessionSummaryTest'`
Expected: compilation fails (`Entry`, `Run`, `Submission`, `stamped` don't exist).

- [ ] **Step 3: Implement the types and move every reader onto them**

The typed flow casts where it needs a typed run (`Flow.saved`'s `Edit` branch, `NumbersScreen`'s prefill). `measured` in `RecordViews` and `sessionSummary` read `run.numbers(session.info.targetFps)`. Debug info says "{n} runs recorded" for a recorded session where it says "typed in" today.

- [ ] **Step 4: Run the tests and the whole suite**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): keep recorded runs in sessions and the outbox"
```

### Task 2: Captures that cover the minute

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/RunCapture.kt`
- Modify: `capture/FrameCapture.kt`
- Test: `capture/RunCaptureTest.kt`, `capture/FrameCaptureTest.kt`

**Interfaces:**

- Produces: `@Serializable data class RunCapture(val startTempC: Double, val endTempC: Double, val frameTimesNs: List<Long>, val gaps: Int, val shizukuLost: Boolean = false)`, `fun RunCapture.complete(): Boolean` (not lost, no gaps, covers the minute), `fun coversCapture(frameTimesNs: List<Long>): Boolean` and `const val CAPTURE_SLACK_SECONDS = 1` (mirrors `rules.ts`).
- Changes: `FrameCapture.record(layer, durationNs, onPoll = {}, stopped: () -> Boolean = { false })` ends after the first poll at which `stopped()` is true.

- [ ] **Step 1: Write the failing tests**

`RunCaptureTest`:

- `coversTheMinute`: frames at k × 16,666,667 ns for k = 1 to 3,600 (the last at 60,000,001,200) cover it.
- `aLateFirstFrameDoesNotCover`: the first frame at 1,500,000,000 ns.
- `anEarlyOrLateLastFrameDoesNotCover`: the last at 58,000,000,000 ns; and one past the slack, at 61,500,000,000.
- `fewerThanTwoFramesDoNotCover`: empty and one frame.
- `gapsOrALostShizukuAreIncomplete`: a covering capture with `gaps = 1` is not complete, nor one with `shizukuLost = true`; with neither it is.

`FrameCaptureTest.stopsEarlyWhenAsked`: a 60 fps `FakeGame`, `record` with `stopped = { now >= 10 s }`; the result is `Capture.Frames`, its last frame lies between 9.5 and 10.5 s, and `coversCapture` is false.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RunCaptureTest' --tests '*FrameCaptureTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to verify they pass**

Same command. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): tell a capture that covers the minute from one that doesn't"
```

### Task 3: The recorded session flow

**Files:**

- Modify: `session/Flow.kt`, `app/RecordCopy.kt` (`currentIndex`), `app/DebugReport.kt` (the new step's progress line), `ui/screens/RecordScreen.kt` (a placeholder branch for `Captured`, replaced in Task 7), `ui/screens/SwitchScreen.kt` (the cooldown also applies to a driver recorded again)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/RecordedFlow.kt`
- Test: `session/RecordedFlowTest.kt`, `session/FlowTest.kt`, `app/DebugReportTest.kt`

**Interfaces:**

- Consumes: `Run`, `Entry` (Task 1); `RunCapture`, `complete()`, `coversCapture` (Task 2).
- Produces:
  - `Step.Captured(val index: Int, val capture: RunCapture)`, serial name `"captured"`: a run captured, waiting for the owner's answer.
  - `Step.Switch` gains `val again: Boolean = false`: the same driver recorded again. `Ready` waits for the cooldown when `index > 0 || again`.
  - `FlowAction.Captured(val capture: RunCapture)`, `FlowAction.Answer(val glitches: Glitches)`, `data object FlowAction.Crashed`, `data object FlowAction.Again`.
  - `Session.after` sends a recorded session's actions to `recordedAfter` in `RecordedFlow.kt`; `Ready`, `SkipWait`, `EndEarly` and `Back` behave as for typed sessions; `Save` changes nothing in a recorded session, and the four new actions change nothing in a typed one.
  - `ChangeAnswer(i)` on a recorded session moves to `Edit(i)` only when run `i` isn't crashed.
  - `currentIndex()` gives a `Captured` step's index. Debug info reads "Run {n} captured, waiting for an answer" for it.

Transitions (anything else leaves the session unchanged):

| From                       | Action                      | To                                                                                                                           |
| -------------------------- | --------------------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| `Playing(i)`               | `Captured(c)`               | `Captured(i, c)`                                                                                                             |
| `Captured(i, c)`, complete | `Answer(g)`                 | run `RecordedRun(order[i], i, c.startTempC, c.endTempC, g, c.frameTimesNs)` added; `Switch(i + 1)`, or `Done` after the last |
| `Captured(i, c)`           | `Crashed`                   | the same run with `CRASHED` added, whatever its coverage; then as above                                                      |
| `Captured(i, _)`           | `Again`                     | `Switch(i, again = true)`                                                                                                    |
| `Edit(i)`, recorded run    | `Answer(g)`                 | that run's `glitches` changed, its frames kept; `Done`                                                                       |
| `Captured(i, _)`           | `EndEarly`, when `canEnd()` | `Done`, the attempt dropped                                                                                                  |

- [ ] **Step 1: Write the failing tests**

`RecordedFlowTest`, with a three-driver recorded session and a complete capture built from frames at k × 16,666,667 ns:

- `capturedMovesPlayingToCaptured`
- `answeringACompleteCaptureAddsTheRunAndMovesOn`: the run's fields as in the table; step `Switch(1)`.
- `answerOnAnIncompleteCaptureChangesNothing`: short, gapped and lost captures each.
- `crashedAddsTheRunWithWhateverItCaptured`
- `againWaitsForTheCooldownBeforeTheSameDriver`: at index 0, `Again` gives `Switch(0, again = true)`; `Ready` 2 °C above the session start changes nothing; within 1 °C it gives `Playing(0, temp)`.
- `theLastAnswerEndsTheSession`
- `changingARecordedAnswerKeepsItsFrames`
- `aCrashedRecordedRunCantBeChanged`: `ChangeAnswer` on it changes nothing.
- `endingEarlyDropsTheCapturedAttempt`
- `capturedOutsidePlayingChangesNothing`
- `typedAndRecordedActionsStayInTheirOwnSessions`: `Save` on a recorded session and `Answer` on a typed one change nothing.

`FlowTest`: a 6a session file's `{"type":"switch","index":1}` still decodes, with `again == false`. `DebugReportTest`: the captured line.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RecordedFlowTest' --tests '*FlowTest' --tests '*DebugReportTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run the tests and the whole suite**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): step through a recorded session"
```

### Task 4: Recording one run

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/RunRecorder.kt`
- Modify: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/FakeGame.kt` (its layers become settable, so a test can start the game after a blocked search)
- Test: `capture/RunRecorderTest.kt`

**Interfaces:**

- Consumes: `FrameCapture` (with `stopped`, Task 2), `RunCapture`, `recordedMetrics`.
- Produces:
  - `const val WARM_UP_SECONDS = 30`
  - `data class RunRequest(val packages: List<String>, val targetFps: Double)`
  - `enum class Blocker { NO_GAME, NO_SHIZUKU }`
  - `sealed interface RunPhase`: `Idle`, `Armed`, `Finding`, `WarmingUp(val endsAtNs: Long)`, `Recording(val startNs: Long, val averageFps: Double?)`, `Blocked(val reason: Blocker)`, `Finished(val capture: RunCapture)`. (`RunState` is taken by the run lines' enum.)
  - `class RunRecorder(capture: FrameCapture, nanoTime: () -> Long, temperature: suspend () -> Double, scope: CoroutineScope, onFinished: () -> Unit = {})` with `val phase: StateFlow<RunPhase>`, `fun arm(request: RunRequest)`, `fun start()`, `fun stop()`, `fun disarm()`.

Behavior:

- `arm`: from any state, `Armed` with the new request, cancelling a run in progress. Arming the request already armed or running changes nothing.
- `start` (from `Armed` or `Blocked`): `Finding`, then the busiest layer of the request's packages. None: `Blocked(NO_GAME)`. `ShellUnavailable`: `Blocked(NO_SHIZUKU)`. Then `WarmingUp(now + 30 s)` for 30 s, then the search again (the game may have crashed or rebuilt its layer), then the start temperature, `Recording`, a 60-second `record` whose polls update `Recording.averageFps` (`recordedMetrics(frames, targetFps)?.averageFps`), the end temperature, and `Finished(RunCapture(...))`. `Capture.ShizukuLost` finishes with an empty, `shizukuLost` capture.
- Entering `Finished` calls `onFinished` once, from the recorder itself, so bringing Muninn back doesn't depend on anyone seeing `Finished` before it's disarmed.
- `stop`: during `Finding` or `WarmingUp`, back to `Armed`; during `Recording`, the capture ends at its next poll and finishes with the frames so far.
- `disarm`: cancels anything and goes `Idle`.

- [ ] **Step 1: Write the failing tests**

`RunRecorderTest` runs in `runTest` with the recorder's scope on `backgroundScope` and `nanoTime = { testScheduler.currentTime * 1_000_000 }`, a 30 fps `FakeGame` layer for `com.example.player`, and temperatures 33.0 then 35.5. `FakeGame` has no frames before its clock moves, so each test advances 2 s before `start()`.

- `armsAndWaitsForStart`
- `warmsUpForThirtySecondsThenRecordsAMinute`: `WarmingUp.endsAtNs` is 30 s after start; `Recording` from 30 s; `Finished` at about 90 s with a complete capture, `startTempC` 33.0 and `endTempC` 35.5; `onFinished` called once.
- `reportsTheAverageWhileRecording`: 5 s into the capture, `averageFps` is within 0.5 of 30.
- `stopDuringTheWarmUpGoesBackToArmed`
- `stopWhileRecordingKeepsTheFramesSoFar`: stopped 20 s in, `Finished` with a capture that doesn't cover the minute.
- `blocksWhenNoLayerIsDrawing`, then after the game's layer appears, `start` reaches `WarmingUp`.
- `blocksWhenTheGameStopsDuringTheWarmUp`: the layer gone 10 s into the warm-up gives `Blocked(NO_GAME)` when it ends.
- `blocksWhenShizukuIsGone`: `FakeGame` failing on its first call gives `Blocked(NO_SHIZUKU)`.
- `finishesLostWhenShizukuStopsWhileRecording`
- `armingTheSameRunAgainKeepsItGoing`: during the warm-up, `arm` with an equal request leaves `WarmingUp`; with another request, `Armed`.
- `disarmGoesIdle`

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RunRecorderTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to verify they pass**

Same command. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): warm up and capture one run"
```

### Task 5: Whether Record can capture

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/RecordReadiness.kt`
- Test: `app/RecordReadinessTest.kt`

**Interfaces:**

- Consumes: `ShizukuStatus` (6b).
- Produces:
  - `enum class RecordReadiness { NOT_INSTALLED, NOT_RUNNING, OUTDATED, NO_PERMISSION, NO_OVERLAY, READY }` and `fun recordReadiness(shizuku: ShizukuStatus, overlayAllowed: Boolean): RecordReadiness` (Shizuku first, then the overlay).
  - `enum class ReadinessAction { GET_SHIZUKU, OPEN_SHIZUKU, ALLOW_SHIZUKU, OPEN_OVERLAY_SETTING, START_SESSION }`
  - `data class ReadinessCopy(val title: String, val body: String, val action: String, val onAction: ReadinessAction, val note: String?, val checkAgain: Boolean)` and `fun readinessCopy(readiness: RecordReadiness): ReadinessCopy`.
  - `const val SHIZUKU_URL = "https://shizuku.rikka.app/"`

Copy (`checkAgain` is true everywhere but `READY`; "Check again" is the secondary button):

| Readiness       | Title                      | Body                                                                                                                                                                                                | Action           | Note                                                                                 |
| --------------- | -------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------- | ------------------------------------------------------------------------------------ |
| `NOT_INSTALLED` | Muninn needs Shizuku       | Muninn reads each frame's timing through Shizuku, a free app that lets it run shell commands. Install Shizuku and start it, then come back here.                                                    | Get Shizuku      |                                                                                      |
| `NOT_RUNNING`   | Shizuku isn't running      | Muninn reads each frame's timing through Shizuku. Start it with wireless debugging, or with root if your Thor is rooted, then come back here.                                                       | Open Shizuku     | Shizuku has to be started again after every reboot unless it's set to start at boot. |
| `OUTDATED`      | Shizuku needs an update    | This version of Shizuku is too old for Muninn. Update it and start it, then come back here.                                                                                                         | Get Shizuku      |                                                                                      |
| `NO_PERMISSION` | Allow Muninn in Shizuku    | Shizuku is running, but Muninn needs your permission to read frame timings through it.                                                                                                              | Allow Muninn     |                                                                                      |
| `NO_OVERLAY`    | Let Muninn draw over games | During a run, Muninn puts a small bar at the top of the game to start the warm-up and stop the run, and shows the timer on the bottom screen. Android asks you to allow this once, in its settings. | Open the setting |                                                                                      |
| `READY`         | Record a session           | Play the same spot once per driver. Muninn warms each one up for 30 seconds, then times every frame for a minute.                                                                                   | Start a session  |                                                                                      |

- [ ] **Step 1: Write the failing tests**

- `shizukuComesBeforeTheOverlay`: every non-ready `ShizukuStatus` with the overlay refused maps to its own readiness; `READY` with the overlay refused is `NO_OVERLAY`; both is `READY`.
- `eachStateNamesWhatToDo`: the table's title and action for each readiness; only `NOT_RUNNING` has a note; only `READY` has no "Check again".

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RecordReadinessTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to verify they pass**

Same command. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): say what Record needs before it can capture"
```

### Task 6: The session view model runs recorded sessions

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/RunControl.kt`, `recording/Recorders.kt`, `recording/AndroidRunControl.kt`
- Modify: `app/SessionState.kt`, `app/SessionViewModel.kt`, `session/Setup.kt` (an issue for a recorded setup that can't capture), `app/RecordCopy.kt` (its text), `app/SessionKeys.kt`, `ui/screens/RecordScreen.kt` (`OpenSetup(Entry.TYPED)` from the typed button), `ui/screens/MuninnApp.kt` (B handled without leaving Record), `MainActivity.kt`, `app/CaptureProbe.kt` callers (Debug info's probe reuses the process recorder's `FrameCapture`)
- Test: `app/SessionViewModelTest.kt`, `app/RunControlTest.kt`, `app/FakeRunControl.kt`, `app/KeysTest.kt`

**Interfaces:**

- Consumes: Tasks 1 to 5.
- Produces, in `app/RunControl.kt`:
  - `interface RunControl { val phase: StateFlow<RunPhase>; fun readiness(): RecordReadiness; fun arm(request: RunRequest, view: RunView); fun disarm() }`. `readiness` blocks (up to a second while Shizuku answers); `arm` also opens the player on the top screen.
  - `data class RunView(val player: String, val driver: String, val game: String, val targetFps: Double, val lines: List<RunLine>, val count: String, val sessionStartTempC: Double)`: what the bar and the panel show.
  - `fun runRequest(session: Session, catalog: Catalog): RunRequest?` (null when the player left the catalog) and `fun runView(session: Session, catalog: Catalog): RunView`.
- `@DeviceOnly object Recorders`: one `RunRecorder` for the process (its own `ShizukuShell`, `System::nanoTime`, the battery temperature, a `SupervisorJob` scope on `Dispatchers.Default`, and an `onFinished` that brings `MainActivity` to the front with `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_REORDER_TO_FRONT`), the current `RunView`, and its `FrameCapture` for Debug info's probe.
- `@DeviceOnly class AndroidRunControl(context: Context, playerOverride: String?) : RunControl`: `readiness` from `AndroidShizuku.status()` and `Settings.canDrawOverlays`; `arm` arms the recorder, keeps the view and opens the first installed package's launch intent on `Display.DEFAULT_DISPLAY` in a new task. In debug builds `MainActivity` passes `DebugProperty.read("debug.muninn.player")`, which replaces the player's packages for both opening and capture. (Task 8 adds starting the service.)
- Changes:
  - `SessionState` gains `readiness: RecordReadiness? = null`, `setupEntry: Entry = Entry.RECORDED` and `run: RunPhase = RunPhase.Idle`.
  - `SessionAction.OpenSetup` becomes `data class OpenSetup(val entry: Entry)`; new `data object OpenPlayer`, `data class Answer(val glitches: Glitches)`, `data object Crashed`, `data object Again`, and `data object Stay` (B on a screen that needs an answer; it changes nothing).
  - `sessionBack` gives `Stay` at `Captured`, so B doesn't leave Record there.
  - `SetupIssue.CaptureNotReady`, raised for a recorded setup when readiness isn't `READY`: "Record needs Shizuku and the overlay permission first."
  - `SessionViewModel(live, facts, store, outbox, env, runs: RunControl)`.

Behavior:

- `ReadDevice` also reads the readiness, in its own coroutine on `env.io` and outside the session lock, so a slow Shizuku never holds up session actions; `Start` makes a session of `setupEntry`.
- The view model mirrors `runs.phase` into `SessionState.run`. On `Finished`, after the session has loaded: a recorded session at `Playing` takes `FlowAction.Captured`, is saved, and the run is disarmed; otherwise the run is disarmed and the session left alone.
- After a recorded session's action: entering `Playing` (from `Ready` or `SkipWait`), or `OpenPlayer` while at `Playing`, calls `runs.arm(runRequest, runView)`; leaving `Playing` for anything but `Captured`, `Discard` and `Submit` call `runs.disarm()`. Typed sessions never touch `runs`.

- [ ] **Step 1: Write the failing tests**

`FakeRunControl` holds a `MutableStateFlow<RunPhase>`, a settable readiness, and records `arm` and `disarm` calls. In `SessionViewModelTest`:

- `readsReadinessWithTheDevice`
- `aRecordedSetupNeedsReadiness`: with `NO_OVERLAY`, `CaptureNotReady` is in `issues` and `Start` makes no session; a typed setup has no such issue.
- `startsARecordedSession`: `entry == RECORDED`.
- `readyArmsTheRunAndOpensThePlayer`: one `arm` with the player's packages, the session's target and a `RunView` naming the first driver.
- `opensThePlayerAgainAfterMuninnWasClosed`: a recorded session saved at `Playing` loads; `OpenPlayer` arms.
- `appliesAFinishedCaptureAndDisarms`: the fake emits `Finished(complete)`; the session reaches `Captured`, is saved, and `disarm` is called.
- `ignoresAFinishedCaptureWhenNotPlaying`: at `Switch`, the session is unchanged and `disarm` is called.
- `answerAndAgainFollowTheFlow`: `Answer(NONE)` moves on; after an incomplete capture, `Again` goes back to the Switch step without arming.
- `backAndDiscardDisarm`
- `submitsARecordedSession`: the outbox holds a `RecordedSubmission`.
- `typedSessionsNeverArm`

`RunControlTest`: `runRequest` takes the player's catalog packages and the session's target; `runView`'s `count` is `driverCount(session)` and its `lines` are `runLines(session, catalog)`; a player missing from the catalog gives a null request. `KeysTest`: B at `Captured` gives `Stay`.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*SessionViewModelTest' --tests '*RunControlTest' --tests '*KeysTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement**

Keep `SessionViewModel` within detekt's limits; move the run side effects into a small class in the same package if it grows past 11 functions.

- [ ] **Step 4: Run the whole check**

Run: `scripts/check-android.sh all`
Expected: lint, test and build pass.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): arm and finish recorded runs from the session"
```

### Task 7: Record's screens for recorded sessions

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/RunCopy.kt`, `ui/screens/RunScreens.kt` (the waiting, answer and incomplete screens)
- Modify: `ui/screens/RecordScreen.kt`, `ui/screens/SwitchScreen.kt`, `ui/screens/NumbersScreen.kt` (`GlitchCards` becomes internal), `ui/screens/SetupScreen.kt`, `ui/screens/SessionCompanion.kt`, `ui/screens/DoneScreen.kt` (no "Change" on a crashed recorded run), `ui/screens/MuninnApp.kt`, `MainActivity.kt`, `app/SessionHint.kt`, `res/values/strings.xml`
- Test: `app/RunCopyTest.kt`, `app/SessionHintTest.kt`

**Interfaces:**

- Consumes: Tasks 1 to 6.
- Produces, in `app/RunCopy.kt`:
  - `fun formatClock(ns: Long, tenths: Boolean): String`: `"0:42"`, `"0:42.3"`, `"1:00"`; negative values read as zero.
  - `data class WaitingCopy(val title: String, val body: String)` and `fun waitingCopy(run: RunPhase, player: String): WaitingCopy`.
  - `data class IncompleteCopy(val title: String, val body: String, val recorded: String)` and `fun incompleteCopy(capture: RunCapture, driver: String): IncompleteCopy` (lost Shizuku, then gaps, then short; `recorded` is the last frame's time as `formatClock`, `"0:00"` without frames).
  - `data class AnswerReadout(val average: String, val low: String, val frames: String)` and `fun answerReadout(capture: RunCapture, targetFps: Double): AnswerReadout` (for 1,801 frames every 33,333,333 ns at target 30: `"30.0"`, `"1% low 30.0"`, `"1,801 frames"`).
  - `fun switchHeading` (in `RecordCopy.kt`) reads "Record {driver} again" for `Switch(again = true)`.
- `CaptureTools(openShizuku: () -> Unit, allowShizuku: () -> Unit, openOverlaySetting: () -> Unit)`, built in `MainActivity` and passed down through `MuninnApp` to `RecordScreen`. "Get Shizuku" opens `SHIZUKU_URL` with `rememberOpenLink`.

Copy:

| Where                                | Text                                                                                                                                                                                                   |
| ------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Setup title, recorded / typed        | New session / New typed session                                                                                                                                                                        |
| Bottom screen spot, recorded         | You'll play the same spot once per driver: a 30-second warm-up, then the minute Muninn records. A save point next to a busy area works well.                                                           |
| Switch, ready body / button          | Muninn opens {player} with a bar at the top of the screen. Switch the driver, go back to your spot and tap Start warm-up. / Open {player}                                                              |
| Switch, again (left column)          | {player} still has {driver} selected. Relaunch the game if it closed, then go back to your spot.                                                                                                       |
| Waiting title (armed, blocked, idle) | Waiting for the run                                                                                                                                                                                    |
| Waiting body, armed                  | Go back to {player}, switch the driver if you haven't, then tap Start warm-up on the bar at the top of the screen.                                                                                     |
| Waiting body, idle                   | Open {player} and Muninn puts the bar back at the top of the screen.                                                                                                                                   |
| Waiting body, no game                | The bar can't see {player} drawing. Start the game, then tap Try again on the bar.                                                                                                                     |
| Waiting body, no Shizuku             | The bar can't reach Shizuku. Start Shizuku, then tap Try again on the bar.                                                                                                                             |
| Running title / body                 | Run under way / The run is going in {player}. Go back to the game and keep playing. While Muninn is in front, the game may stop drawing.                                                               |
| Waiting buttons                      | Open {player} (primary) / Back to the steps (link)                                                                                                                                                     |
| Answer title / body                  | How did {driver} look? / Answer for the run you just played.                                                                                                                                           |
| Answer readout label / button        | fps average over the minute / Save answer                                                                                                                                                              |
| Short title / body                   | The run stopped early / Muninn got {time} of the minute from {driver}. If the game closed or froze, say it crashed. If not, record the run again.                                                      |
| Gaps title / body                    | Muninn missed some frames / Shizuku fell behind for part of the run, so the numbers for {driver} would be off. Record the run again, or say it crashed if the game closed or froze.                    |
| Lost title / body                    | Shizuku stopped during the run / Muninn lost Shizuku, so it has no frames for {driver}. Start Shizuku again, then record the run again. If the game closed or froze, say it crashed.                   |
| Incomplete readout label / buttons   | of the minute recorded / Record it again (primary), It crashed (tonal)                                                                                                                                 |
| Done privacy line, recorded          | Muninn sends each run's frame times with the Thor model, its Android build, the player's version and the temperatures. Frame times stay private. The server keeps only a keyed hash of this Thor's ID. |

Screens follow `RecordColumns`: work on the left, the readout and the primary action on the right, the Discard link under it as on the typed screens. B does nothing on the answer and incomplete screens (Task 6's `Stay`); on the waiting screen it is "Back to the steps". The answer screen pre-selects nothing; the edit variant pre-selects the run's answer and has no Discard link.

- [ ] **Step 1: Write the failing tests**

`RunCopyTest`: `formatClock` for 0, 42.3 s (with and without tenths), 60 s and a negative value; `waitingCopy` for `Armed`, `Idle`, both blockers and `Recording`; `incompleteCopy` picks lost over gaps over short, with `recorded` `"0:42"` for a capture ending at 42.3 s; `answerReadout` as above; `switchHeading` for a driver recorded again. `SessionHintTest`: the legend on the answer and incomplete screens.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RunCopyTest' --tests '*SessionHintTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement the copy, then the screens through the impeccable skill**

Read `reference/craft-floor.md` before the first UI edit. Reuse `RecordColumns`, `ReadoutNumber`, `RunList`, `GlitchCards`, `PrimaryButton`, `TonalButton`, `TextLink` and `DiscardLink`; add no new tokens.

- [ ] **Step 4: Run the whole check**

Run: `scripts/check-android.sh all`
Expected: lint, test and build pass.

- [ ] **Step 5: Commit**

```bash
git add -A android/app/src
git commit -m "feat(android): show recorded sessions on Record"
```

### Task 8: The bar, the live panel and the run service

**Files:**

- Modify: `app/RunCopy.kt`, `recording/Recorders.kt`, `recording/AndroidRunControl.kt`, `android/app/src/main/AndroidManifest.xml`, `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `MainActivity.kt`
- Create: `ui/run/RunBar.kt`, `ui/run/RunPanel.kt`, `recording/RunService.kt`, `res/drawable/ic_run.xml`
- Test: `app/RunCopyTest.kt`

**Interfaces:**

- Consumes: Tasks 4 to 7; `bottomDisplay` and `canHoldPresentation` (6b's `app/Displays.kt`).
- Produces, in `app/RunCopy.kt`:
  - `data class RunOverlays(val bar: Boolean, val panel: Boolean)` and `fun runOverlays(muninnDisplay: Int?): RunOverlays`: null means Muninn's activity is stopped (both shown); Muninn on the default display hides both; Muninn on another display hides the panel only.
  - `enum class BarButton { START, STOP, RETRY }`, `data class BarCopy(val text: String, val clock: String?, val live: Boolean, val button: BarButton?)` and `fun barCopy(phase: RunPhase, view: RunView, nowNs: Long): BarCopy?` (null when the bar is hidden: `Idle`, `Finished`).
  - `data class PanelCopy(val header: String, val target: String, val lines: List<RunLine>, val clock: String, val caption: String, val status: String)` and `fun panelCopy(phase: RunPhase, view: RunView, nowNs: Long): PanelCopy?` (null outside `Finding`, `WarmingUp` and `Recording`).
- `Recorders` gains `muninnDisplay: MutableStateFlow<Int?>`, which `MainActivity` sets in `onStart` and clears in `onStop`.
- `AndroidRunControl.arm` also starts `RunService` as a foreground service.
- `@DeviceOnly class RunService : LifecycleService(), SavedStateRegistryOwner`: starts in the foreground (channel "Runs", low importance, text "Timing {driver} in {player}"; the `specialUse` type passed only on API 34 and later, so Lint's InlinedApi stays quiet), returns `START_NOT_STICKY`, shows the bar as a `ComposeView` overlay at the top end of the default display and the panel on `bottomDisplay(...)` as `barCopy`, `panelCopy` and `runOverlays` say, and polls the battery temperature every 5 seconds for the panel. On `Idle` it removes its windows and stops.

Copy:

| Phase       | Bar                                                           | Panel row for the current driver | Panel caption                                                                 | Panel status           |
| ----------- | ------------------------------------------------------------- | -------------------------------- | ----------------------------------------------------------------------------- | ---------------------- |
| `Armed`     | {driver}, Start warm-up                                       | (no panel)                       |                                                                               |                        |
| `Finding`   | Looking for {player}                                          | looking for the game             | Warming up {driver}. Keep playing in the same area; recording starts at zero. | {count} · warming up   |
| `WarmingUp` | Warming up, clock counting down, Stop                         | warming up                       | the same                                                                      | {count} · warming up   |
| `Recording` | Recording {driver}, clock counting up, Stop                   | {fps} fps so far                 | Recording {driver}. Keep playing in the same area.                            | {count} · warm-up done |
| `Blocked`   | Can't see {player} drawing, or Can't reach Shizuku; Try again | (no panel)                       |                                                                               |                        |

The panel's header is "{game} · {player}" with "target {fps} fps" at the end; its clock shows tenths; its status line ends with the temperatures as `temps_line` reads them. The bar's clock shows whole seconds.

- [ ] **Step 1: Write the failing tests**

`RunCopyTest`: `runOverlays` for null, the default display and display 4; `barCopy` for each phase in the table (button, live dot, clock `"0:24"` 5.6 s into the warm-up and `"0:42"` 42 s into the capture), hidden for `Idle` and `Finished`; `panelCopy` replaces the current driver's line detail as in the table, shows `"0:24.4"` and `"0:42.0"`, and is null for `Armed` and `Blocked`.

- [ ] **Step 2: Run them to verify they fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*RunCopyTest'`
Expected: compilation fails.

- [ ] **Step 3: Implement the copy, then the overlays and the service through the impeccable skill**

Add `androidx-lifecycle-service` (version ref `lifecycle`). Manifest: the three permissions, and `<service android:name=".recording.RunService" android:exported="false" android:foregroundServiceType="specialUse">` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="Times the frames of a game the owner is benchmarking" />`. The overlays set the view tree's lifecycle and saved-state owners to the service and use `MuninnTheme`. The bar is `WRAP_CONTENT` with `FLAG_NOT_FOCUSABLE` and `FLAG_NOT_TOUCH_MODAL`; the panel is `MATCH_PARENT` with `FLAG_NOT_FOCUSABLE` and `FLAG_NOT_TOUCHABLE`.

- [ ] **Step 4: Run the whole check**

Run: `scripts/check-android.sh all`
Expected: lint, test and build pass, the minified release included.

- [ ] **Step 5: Commit**

```bash
git add -A android
git commit -m "feat(android): run recorded runs over the game"
```

### Task 9: Check on the emulator, then docs

**Files:**

- Modify: `CLAUDE.md`, `DESIGN.md` (the run bar and the live panel as components), `docs/superpowers/specs/2026-12-10-muninn-design.md` only where it disagrees with what shipped

- [ ] **Step 1: Walk through a recorded session on the `muninn-thor` emulator**

Install a stub of a catalog player (as CLAUDE.md describes), start Shizuku, `adb shell setprop debug.muninn.soc SM8550` and `adb shell setprop debug.muninn.player com.android.camera2`. Check, capturing each step at 960 × 540 dp on the top screen and the second display: Record home in each readiness state Shizuku and the overlay setting allow; the overlay permission screen opening Android's setting; a session with two drivers where "Open {player}" opens the camera with the bar; the warm-up and the capture with the live panel on the second display; Muninn coming back with the answer screen; Stop during a capture giving the incomplete screen, "Record it again" and its cooldown; Muninn brought to the front mid-run hiding both overlays; Done and submit to staging. Look at every capture and fix what's off before the next pass.

- [ ] **Step 2: Update the docs**

CLAUDE.md: the Record flow for recorded sessions, `debug.muninn.player`, the emulator walkthrough, and the run service. DESIGN.md: the run bar and the live panel under components. Run any new copy through the humanizer.

- [ ] **Step 3: Run the checks and commit**

Run: `scripts/check-base.sh all && scripts/check-android.sh all`
Expected: PASS.

```bash
git add CLAUDE.md DESIGN.md docs
git commit -m "docs: describe recorded sessions"
```
