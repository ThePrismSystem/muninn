package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.session.DeviceSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val NS_PER_MS = 1_000_000L
private const val PACKAGE = "com.example.player"
private const val LAYER = "SurfaceView[$PACKAGE/$PACKAGE.Main](BLAST)#3"

@OptIn(ExperimentalCoroutinesApi::class)
class RunRecorderTest {
    private val atStart = DeviceSettings("High performance", "Smart")
    private val request = RunRequest(listOf(PACKAGE), 30.0, atStart)
    private val drawing = FakeLayer(LAYER, fps = 30.0)
    private var finished = 0

    /** What each read of the Thor's settings gives, in turn; the last one repeats. */
    private var readings = ArrayDeque(listOf<DeviceSettings?>(atStart))
    private var reads = 0

    private fun TestScope.clock(): () -> Long = { testScheduler.currentTime * NS_PER_MS }

    private fun TestScope.recorder(game: FakeGame): RunRecorder {
        val temps = ArrayDeque(listOf(33.0, 35.5))
        val settings =
            suspend {
                reads += 1
                if (readings.size > 1) readings.removeFirst() else readings.first()
            }
        return RunRecorder(FrameCapture(game, clock()), clock(), { temps.removeFirst() }, backgroundScope, settings) {
            finished += 1
        }
    }

    private fun TestScope.game(
        vararg layers: FakeLayer,
        failOnCall: Int? = null,
    ) = FakeGame(clock(), layers.toList(), failOnCall)

    /** Armed and started 2 s in, once the fake game has frames to find. */
    private fun TestScope.started(game: FakeGame = game(drawing)): RunRecorder {
        val recorder = recorder(game)
        advanceTimeBy(2_000)
        recorder.arm(request)
        recorder.start()
        runCurrent()
        return recorder
    }

    private fun TestScope.after(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun armsAndWaitsForStart() =
        runTest {
            val recorder = recorder(game(drawing))
            assertEquals(RunPhase.Idle, recorder.phase.value)
            recorder.arm(request)
            after(60_000)
            assertEquals(RunPhase.Armed, recorder.phase.value)
        }

    @Test
    fun warmsUpForThirtySecondsThenRecordsAMinute() =
        runTest {
            val recorder = started()
            assertEquals(RunPhase.WarmingUp(32_000 * NS_PER_MS), recorder.phase.value)
            after(30_000)
            assertEquals(32_000 * NS_PER_MS, assertIs<RunPhase.Recording>(recorder.phase.value).startNs)
            after(60_000)
            val capture = assertIs<RunPhase.Finished>(recorder.phase.value).capture
            assertTrue(capture.complete())
            assertEquals(33.0, capture.startTempC)
            assertEquals(35.5, capture.endTempC)
            assertEquals(1, finished)
        }

    @Test
    fun readsTheSettingsAsTheCaptureStartsAndEnds() =
        runTest {
            val recorder = started()
            after(90_000)
            val capture = assertIs<RunPhase.Finished>(recorder.phase.value).capture
            assertEquals(2, reads)
            assertFalse(capture.settingsMoved)
        }

    @Test
    fun marksARunWhoseSettingsMovedDuringTheCapture() =
        runTest {
            readings = ArrayDeque(listOf(atStart, atStart.copy(fanSetting = "Sport")))
            val recorder = started()
            after(90_000)
            val capture = assertIs<RunPhase.Finished>(recorder.phase.value).capture
            assertTrue(capture.settingsMoved)
            assertFalse(capture.complete())
        }

    @Test
    fun leavesARunUnmarkedWhenTheSettingsCantBeRead() =
        runTest {
            readings = ArrayDeque(listOf(null, DeviceSettings()))
            val recorder = started()
            after(90_000)
            assertFalse(assertIs<RunPhase.Finished>(recorder.phase.value).capture.settingsMoved)
        }

    @Test
    fun reportsTheAverageWhileRecording() =
        runTest {
            val recorder = started()
            after(35_000)
            val average = assertNotNull(assertIs<RunPhase.Recording>(recorder.phase.value).averageFps)
            assertEquals(30.0, average, 0.5)
        }

    @Test
    fun stopDuringTheWarmUpGoesBackToArmed() =
        runTest {
            val recorder = started()
            after(10_000)
            recorder.stop()
            after(100_000)
            assertEquals(RunPhase.Armed, recorder.phase.value)
            assertEquals(0, finished)
        }

    @Test
    fun stopWhileRecordingKeepsTheFramesSoFar() =
        runTest {
            val recorder = started()
            after(50_000)
            recorder.stop()
            after(500)
            val capture = assertIs<RunPhase.Finished>(recorder.phase.value).capture
            assertTrue(capture.frameTimesNs.size > 500)
            assertFalse(capture.complete())
        }

    @Test
    fun blocksWhenNoLayerIsDrawing() =
        runTest {
            val game = game()
            val recorder = started(game)
            assertEquals(RunPhase.Blocked(Blocker.NO_GAME), recorder.phase.value)
            game.layers = listOf(drawing)
            recorder.start()
            runCurrent()
            assertIs<RunPhase.WarmingUp>(recorder.phase.value)
        }

    @Test
    fun blocksWhenTheGameStopsDuringTheWarmUp() =
        runTest {
            val recorder = started(game(drawing.copy(goneAfterNs = 12_000 * NS_PER_MS)))
            assertIs<RunPhase.WarmingUp>(recorder.phase.value)
            after(30_000)
            assertEquals(RunPhase.Blocked(Blocker.NO_GAME), recorder.phase.value)
        }

    @Test
    fun blocksWhenShizukuIsGone() =
        runTest {
            val recorder = started(game(drawing, failOnCall = 1))
            assertEquals(RunPhase.Blocked(Blocker.NO_SHIZUKU), recorder.phase.value)
        }

    @Test
    fun finishesLostWhenShizukuStopsWhileRecording() =
        runTest {
            // Two calls for each search, then the capture's polls.
            val recorder = started(game(drawing, failOnCall = 10))
            after(30_000 + 5_000)
            val capture = assertIs<RunPhase.Finished>(recorder.phase.value).capture
            assertTrue(capture.shizukuLost)
            assertTrue(capture.frameTimesNs.isEmpty())
        }

    @Test
    fun armingTheSameRunAgainKeepsItGoing() =
        runTest {
            val recorder = started()
            after(10_000)
            recorder.arm(request.copy())
            assertIs<RunPhase.WarmingUp>(recorder.phase.value)
            recorder.arm(request.copy(targetFps = 60.0))
            after(60_000)
            assertEquals(RunPhase.Armed, recorder.phase.value)
        }

    @Test
    fun stopBeforeTheRunStartsChangesNothing() =
        runTest {
            val recorder = recorder(game(drawing))
            recorder.stop()
            assertEquals(RunPhase.Idle, recorder.phase.value)
            recorder.arm(request)
            recorder.stop()
            after(1_000)
            assertEquals(RunPhase.Armed, recorder.phase.value)
        }

    @Test
    fun disarmGoesIdle() =
        runTest {
            val recorder = started()
            after(40_000)
            recorder.disarm()
            after(100_000)
            assertEquals(RunPhase.Idle, recorder.phase.value)
            assertEquals(0, finished)
        }
}
