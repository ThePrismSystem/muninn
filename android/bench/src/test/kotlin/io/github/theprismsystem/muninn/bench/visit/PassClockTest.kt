package io.github.theprismsystem.muninn.bench.visit

import org.junit.Test
import kotlin.test.assertEquals

class PassClockTest {
    private val second = 1_000_000_000L
    private val clock = PassClock(warmUpNs = 10 * second, measuredNs = 40 * second, basePipelines = 24, pipelines = 96)

    private fun at(seconds: Double) = (seconds * second).toLong()

    @Test
    fun onlyTheBasePipelinesDuringTheWarmUp() =
        assertEquals(listOf(24, 24, 24), listOf(0.0, 9.99, 10.0).map { clock.pipelinesInUse(at(it)) })

    @Test
    fun newPipelinesArriveWhileMeasuring() = assertEquals(60, clock.pipelinesInUse(at(30.0)))

    @Test
    fun everyPipelineByTheEnd() =
        assertEquals(listOf(96, 96, 96), listOf(49.99, 50.0, 60.0).map { clock.pipelinesInUse(at(it)) })

    @Test
    fun phasesFollowTheClock() =
        assertEquals(
            listOf(PassPhase.WARMING, PassPhase.MEASURING, PassPhase.MEASURING, PassPhase.DONE),
            listOf(9.99, 10.0, 49.99, 50.0).map { clock.phase(at(it)) },
        )

    @Test
    fun keepsAnEvenPace() {
        val last = 5 * second
        assertEquals(last + 16_666_666, Pacer(60).next(nowNs = last + 5_000_000, lastNs = last))
    }

    @Test
    fun aLateFrameKeepsTheSchedule() {
        val last = 5 * second
        assertEquals(last + 16_666_666, Pacer(60).next(nowNs = last + 20_000_000, lastNs = last))
    }

    @Test
    fun doesntCatchUpAfterALongFrame() {
        val last = 5 * second
        assertEquals(last + 50_000_000, Pacer(60).next(nowNs = last + 50_000_000, lastNs = last))
    }

    @Test
    fun theFirstFrameStartsNow() = assertEquals(7L, Pacer(30).next(nowNs = 7, lastNs = null))
}
