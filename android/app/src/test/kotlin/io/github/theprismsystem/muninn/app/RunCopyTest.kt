package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.Blocker
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.sampleCatalog
import org.junit.Test
import kotlin.test.assertEquals

private const val NS_PER_MS = 1_000_000L

class RunCopyTest {
    private val minute = (0L..1_800L).map { it * 33_333_333L }
    private val complete = RunCapture(34.0, 36.5, minute, gaps = 0)
    private val short = complete.copy(frameTimesNs = minute.filter { it <= 42_300 * NS_PER_MS })

    @Test
    fun formatsTheClock() {
        assertEquals("0:00", formatClock(0, tenths = false))
        assertEquals("0:00.0", formatClock(0, tenths = true))
        assertEquals("0:42", formatClock(42_300 * NS_PER_MS, tenths = false))
        assertEquals("0:42.3", formatClock(42_300 * NS_PER_MS, tenths = true))
        assertEquals("1:00", formatClock(60_000 * NS_PER_MS, tenths = false))
        assertEquals("0:00", formatClock(-5 * NS_PER_MS, tenths = false))
    }

    @Test
    fun saysWhatTheRunIsWaitingFor() {
        val waiting = "Waiting for the run"
        assertEquals(waiting, waitingCopy(RunPhase.Armed, "Eden Duo").title)
        assertEquals(
            "Go back to Eden Duo, switch the driver if you haven't, then tap Start warm-up on the bar at the top " +
                "of the screen.",
            waitingCopy(RunPhase.Armed, "Eden Duo").body,
        )
        assertEquals(
            "Open Eden Duo and Muninn puts the bar back at the top of the screen.",
            waitingCopy(RunPhase.Idle, "Eden Duo").body,
        )
        assertEquals(
            "The bar can't see Eden Duo drawing. Start the game, then tap Try again on the bar.",
            waitingCopy(RunPhase.Blocked(Blocker.NO_GAME), "Eden Duo").body,
        )
        assertEquals(
            "The bar can't reach Shizuku. Start Shizuku, then tap Try again on the bar.",
            waitingCopy(RunPhase.Blocked(Blocker.NO_SHIZUKU), "Eden Duo").body,
        )
        val running = waitingCopy(RunPhase.Recording(0, null), "Eden Duo")
        assertEquals("Run under way", running.title)
        assertEquals(
            "The run is going in Eden Duo. Go back to the game and keep playing. While Muninn is in front, the game " +
                "may stop drawing.",
            running.body,
        )
        assertEquals(running, waitingCopy(RunPhase.WarmingUp(0), "Eden Duo"))
    }

    @Test
    fun namesWhyACaptureIsIncomplete() {
        val lost = incompleteCopy(RunCapture(34.0, 36.5, emptyList(), gaps = 0, shizukuLost = true), "Stock")
        assertEquals("Shizuku stopped during the run", lost.title)
        assertEquals("0:00", lost.recorded)
        assertEquals("Muninn missed some frames", incompleteCopy(complete.copy(gaps = 3), "Stock").title)
        val stopped = incompleteCopy(short, "Stock")
        assertEquals("The run stopped early", stopped.title)
        assertEquals("0:42", stopped.recorded)
        assertEquals(
            "Muninn got 0:42 of the minute from Stock. If the game closed or froze, say it crashed. If not, record " +
                "the run again.",
            stopped.body,
        )
        assertEquals(
            "Shizuku stopped during the run",
            incompleteCopy(short.copy(gaps = 1, shizukuLost = true), "Stock").title,
        )
    }

    @Test
    fun readsOutWhatACaptureMeasured() {
        assertEquals(AnswerReadout("30.0", "1% low 30.0", "1,801 frames"), answerReadout(complete.frameTimesNs, 30.0))
    }

    @Test
    fun headsTheSwitchStepForADriverRecordedAgain() {
        val info =
            SessionInfo(
                "switch",
                "eden-duo",
                "tears-of-the-kingdom",
                30.0,
                "Standard",
                "Smart",
                "thor-pro",
                "Adreno 740",
                "b",
                "1",
            )
        val session =
            Session(
                "id",
                info,
                listOf(CustomDriver("k11mch1", "v26.1.0"), StockDriver("V@0762.10")),
                33.8,
                emptyList(),
                Step.Switch(1, again = true),
                Entry.RECORDED,
            )
        assertEquals("Record Stock again", switchHeading(session, sampleCatalog()))
        assertEquals(
            "Switch Eden Duo to the stock driver",
            switchHeading(session.copy(step = Step.Switch(1)), sampleCatalog()),
        )
    }
}
