package io.github.theprismsystem.muninn.capture

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FRAME_NS = 16_666_667L
private const val MINUTE_FRAMES = 3_600L
private const val FORTY_SECONDS_NS = 40_000_000_000L

class RunCaptureTest {
    private val minute = (1L..MINUTE_FRAMES).map { it * FRAME_NS }

    private fun capture(
        frames: List<Long> = minute,
        gaps: Int = 0,
        lost: Boolean = false,
    ) = RunCapture(33.8, 35.1, frames, gaps, lost)

    @Test
    fun coversTheMinute() {
        assertTrue(coversCapture(minute))
        assertTrue(minute.last() == 60_000_001_200L)
    }

    @Test
    fun aLateFirstFrameDoesNotCover() {
        assertFalse(coversCapture(listOf(1_500_000_000L) + minute.drop(100)))
    }

    @Test
    fun anEarlyOrLateLastFrameDoesNotCover() {
        assertFalse(coversCapture(minute.filter { it <= 58_000_000_000L }))
        assertFalse(coversCapture(minute + 61_500_000_000L))
    }

    @Test
    fun fewerThanTwoFramesDoNotCover() {
        assertFalse(coversCapture(emptyList()))
        assertFalse(coversCapture(listOf(FRAME_NS)))
    }

    @Test
    fun gapsOrALostShizukuAreIncomplete() {
        assertTrue(capture().complete())
        assertFalse(capture(gaps = 1).complete())
        assertFalse(capture(lost = true).complete())
        assertFalse(capture(frames = minute.take(100)).complete())
    }

    @Test
    fun coversAFortySecondWindow() {
        val forty = minute.filter { it <= FORTY_SECONDS_NS }
        assertTrue(coversWindow(forty, FORTY_SECONDS_NS))
        assertFalse(coversWindow(minute, FORTY_SECONDS_NS))
        assertFalse(coversWindow(forty.filter { it <= 38_000_000_000L }, FORTY_SECONDS_NS))
    }
}
