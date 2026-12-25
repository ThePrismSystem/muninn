package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertEquals

private fun presents(
    vararg times: Long,
    full: Boolean = false,
): Latency = Latency(refreshPeriodNs = 16_666_666, presentsNs = times.toList(), full = full)

class FrameRecorderTest {
    @Test
    fun keepsEachFrameOnceAcrossOverlappingPolls() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(900, 1_100, 1_200))
        recorder.add(presents(1_100, 1_200, 1_300))
        assertEquals(listOf(100L, 200L, 300L), recorder.frameTimesNs())
    }

    @Test
    fun keepsAPresentTimeRepeatedInOnePollOnce() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(1_100, 1_100, 1_200))
        recorder.add(presents(1_200, 1_200, 1_300))
        assertEquals(listOf(100L, 200L, 300L), recorder.frameTimesNs())
    }

    @Test
    fun keepsOnlyTheCapturesTime() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(1_000, 1_500, 2_000, 2_001))
        assertEquals(listOf(500L, 1_000L), recorder.frameTimesNs())
    }

    @Test
    fun countsAGapWhenAFullPollStartsAfterTheLastFrameKept() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(1_100, 1_200))
        recorder.add(presents(1_200, 1_300, full = true))
        recorder.add(presents(1_250, 1_400, full = true))
        assertEquals(0, recorder.gaps)
        recorder.add(presents(1_500, 1_600, full = true))
        assertEquals(1, recorder.gaps)
        assertEquals(listOf(100L, 200L, 300L, 400L, 500L, 600L), recorder.frameTimesNs())
    }

    @Test
    fun doesNotCountAGapBeforeAnyFrame() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(1_100, 1_200, full = true))
        assertEquals(0, recorder.gaps)
    }

    @Test
    fun takesAFullPollWithNoFramePresentedYet() {
        val recorder = FrameRecorder(startNs = 1_000, durationNs = 1_000)
        recorder.add(presents(1_100))
        recorder.add(presents(full = true))
        assertEquals(0, recorder.gaps)
        assertEquals(listOf(100L), recorder.frameTimesNs())
    }
}
