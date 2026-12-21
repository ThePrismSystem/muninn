package io.github.theprismsystem.muninn.capture

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NS_PER_MS = 1_000_000L
private const val NS_PER_SECOND = 1_000_000_000L
private const val GAME = "SurfaceView[dev.example/dev.example.Main](BLAST)#12"

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.clock(): () -> Long = { testScheduler.currentTime * NS_PER_MS }

@OptIn(ExperimentalCoroutinesApi::class)
class FrameCaptureTest {
    @Test
    fun capturesAMinuteAtSixtyFps() =
        runTest {
            val capture = FrameCapture(FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0))), clock())
            val frames = assertIs<Capture.Frames>(capture.record(GAME, CAPTURE_SECONDS * NS_PER_SECOND))
            assertEquals(0, frames.gaps)
            assertTrue(frames.frameTimesNs.size in 3_599..3_601, "${frames.frameTimesNs.size} frames")
            assertTrue(frames.frameTimesNs.first() <= 16_666_667)
            assertTrue(frames.frameTimesNs.last() in 59_980_000_000..60_000_000_000)
            assertEquals(60.0, assertNotNull(recordedMetrics(frames.frameTimesNs, 60.0)).averageFps, 0.1)
        }

    @Test
    fun countsGapsWhenPollingFallsBehind() =
        runTest {
            val game = FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0)))
            val capture = FrameCapture(game, clock(), pollIntervalMs = 3_000)
            val frames = assertIs<Capture.Frames>(capture.record(GAME, CAPTURE_SECONDS * NS_PER_SECOND))
            assertTrue(frames.gaps > 0)
        }

    @Test
    fun keepsTheFramesWhenTheLayerGoesAway() =
        runTest {
            val game = FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0, goneAfterNs = 10 * NS_PER_SECOND)))
            val capture = FrameCapture(game, clock())
            val frames = assertIs<Capture.Frames>(capture.record(GAME, CAPTURE_SECONDS * NS_PER_SECOND))
            assertEquals(CAPTURE_SECONDS * 1_000L, testScheduler.currentTime)
            assertTrue(frames.frameTimesNs.last() < 10 * NS_PER_SECOND)
            assertTrue(frames.frameTimesNs.size > 500)
        }

    @Test
    fun stopsEarlyWhenAsked() =
        runTest {
            val now = clock()
            val capture = FrameCapture(FakeGame(now, listOf(FakeLayer(GAME, fps = 60.0))), now)
            val result =
                capture.record(
                    GAME,
                    CAPTURE_SECONDS * NS_PER_SECOND,
                    stopped = { now() >= 10 * NS_PER_SECOND },
                )
            val frames = assertIs<Capture.Frames>(result)
            assertTrue(frames.frameTimesNs.last() in 9_500_000_000..10_500_000_000, "${frames.frameTimesNs.last()}")
            assertFalse(coversCapture(frames.frameTimesNs))
        }

    @Test
    fun endsWithShizukuLostWhenTheShellFails() =
        runTest {
            val game = FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0)), failOnCall = 3)
            assertEquals(Capture.ShizukuLost, FrameCapture(game, clock()).record(GAME, CAPTURE_SECONDS * NS_PER_SECOND))
        }

    @Test
    fun findsTheLayerThatIsDrawing() =
        runTest {
            val layers =
                listOf(
                    FakeLayer("dev.example/dev.example.Main#11"),
                    FakeLayer(GAME, fps = 60.0),
                    FakeLayer("SurfaceView[dev.other/dev.other.Main](BLAST)#20", fps = 120.0),
                )
            val capture = FrameCapture(FakeGame(clock(), layers), clock())
            delay(2_000)
            assertEquals(GAME, capture.findLayer(listOf("dev.example")))
        }

    @Test
    fun findsNoLayerWithoutRunningLatencyWhenNoneMatches() =
        runTest {
            val game = FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0)))
            assertNull(FrameCapture(game, clock()).findLayer(listOf("dev.missing")))
            assertEquals(listOf(listOf("dumpsys", "SurfaceFlinger", "--list")), game.calls)
        }

    @Test
    fun reportsFramesAfterEachPoll() =
        runTest {
            val counts = mutableListOf<Int>()
            val capture = FrameCapture(FakeGame(clock(), listOf(FakeLayer(GAME, fps = 60.0))), clock())
            capture.record(GAME, 2 * NS_PER_SECOND) { counts += it.size }
            assertEquals(9, counts.size)
            assertEquals(counts.sorted(), counts)
            assertEquals(120, counts.last())
        }

    @Test
    fun recordsFromAGivenStart() =
        runTest {
            val now = clock()
            val capture = FrameCapture(FakeGame(now, listOf(FakeLayer(GAME, fps = 60.0))), now)
            val frames =
                assertIs<Capture.Frames>(
                    capture.record(GAME, 10 * NS_PER_SECOND, startNs = 5 * NS_PER_SECOND),
                )
            assertEquals(15_000L, testScheduler.currentTime)
            assertEquals(0, frames.gaps)
            assertTrue(frames.frameTimesNs.first() in 1..16_666_667, "first at ${frames.frameTimesNs.first()}")
            assertTrue(frames.frameTimesNs.last() in 9_980_000_000..10_000_000_000)
            assertTrue(frames.frameTimesNs.size in 599..601, "${frames.frameTimesNs.size} frames")
        }

    @Test
    fun aStartInThePastKeepsTheFramesSinceThen() =
        runTest {
            val now = clock()
            val capture = FrameCapture(FakeGame(now, listOf(FakeLayer(GAME, fps = 60.0))), now)
            delay(1_000)
            val frames =
                assertIs<Capture.Frames>(capture.record(GAME, 2 * NS_PER_SECOND, startNs = NS_PER_SECOND / 2))
            assertTrue(frames.frameTimesNs.first() in 1..16_666_667)
            assertTrue(frames.frameTimesNs.size in 119..121, "${frames.frameTimesNs.size} frames")
        }
}
