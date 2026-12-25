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
private const val WARM_UP_ENDS_NS = 30_000 * NS_PER_MS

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
    fun saysThePlayerLeftTheCatalog() {
        val gone = playerGoneCopy("eden-duo")
        assertEquals("Muninn can't open eden-duo", gone.title)
        assertEquals(
            "eden-duo isn't in Muninn's catalog any more, so Muninn can't open it to record a run, and the server " +
                "won't take a session for it. Discard this session and start one with another player.",
            gone.body,
        )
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
        val moved = incompleteCopy(complete.copy(settingsMoved = true), "Stock")
        assertEquals("A setting changed during the run", moved.title)
        assertEquals(
            "The Thor's settings changed while Stock ran, so its numbers don't match the rest of the session. " +
                "Set them back, then record the run again.",
            moved.body,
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

    private val view =
        RunView(
            player = "Eden Duo",
            playerId = "eden-duo",
            driver = "k11mch1 v26.1.0",
            game = "Tears of the Kingdom",
            targetFps = 30.0,
            lines =
                listOf(
                    RunLine("Stock", "30.0 fps · low 28.0", RunState.DONE),
                    RunLine("k11mch1 v26.1.0", "now", RunState.NOW),
                    RunLine("Turnip", "after that", RunState.LATER),
                ),
            count = "Driver 2 of 3",
            sessionStartTempC = 33.8,
        )
    private val warming = RunPhase.WarmingUp(WARM_UP_ENDS_NS)
    private val fiveSixIn = 5_600 * NS_PER_MS
    private val recording = RunPhase.Recording(startNs = 100 * NS_PER_MS, averageFps = 27.6)
    private val fortyTwoIn = 42_100 * NS_PER_MS

    @Test
    fun keepsTheOverlaysOffMuninn() {
        assertEquals(RunOverlays(bar = true, panel = true), runOverlays(null))
        assertEquals(RunOverlays(bar = false, panel = false), runOverlays(0))
        assertEquals(RunOverlays(bar = true, panel = false), runOverlays(4))
        // Without the overlay permission every add would throw, so neither is tried until it's back.
        assertEquals(RunOverlays(bar = false, panel = false), runOverlays(null, overlaysAllowed = false))
        assertEquals(RunOverlays(bar = false, panel = false), runOverlays(4, overlaysAllowed = false))
    }

    @Test
    fun saysWhatTheBarDoesInEachPhase() {
        assertEquals(BarCopy("k11mch1 v26.1.0", null, live = false, BarButton.START), barCopy(RunPhase.Armed, view, 0))
        assertEquals(BarCopy("Looking for Eden Duo", null, live = false, null), barCopy(RunPhase.Finding, view, 0))
        assertEquals(BarCopy("Warming up", "0:24", live = true, BarButton.STOP), barCopy(warming, view, fiveSixIn))
        assertEquals(
            BarCopy("Recording k11mch1 v26.1.0", "0:42", live = true, BarButton.STOP),
            barCopy(recording, view, fortyTwoIn),
        )
        assertEquals(
            BarCopy("Can't see Eden Duo drawing", null, live = false, BarButton.RETRY),
            barCopy(RunPhase.Blocked(Blocker.NO_GAME), view, 0),
        )
        assertEquals(
            BarCopy("Can't reach Shizuku", null, live = false, BarButton.RETRY),
            barCopy(RunPhase.Blocked(Blocker.NO_SHIZUKU), view, 0),
        )
        assertEquals(null, barCopy(RunPhase.Idle, view, 0))
        assertEquals(null, barCopy(RunPhase.Finished(complete), view, 0))
    }

    @Test
    fun showsTheWarmUpOnTheBottomScreen() {
        val panel = panelCopy(warming, view, fiveSixIn)
        assertEquals(
            PanelCopy(
                header = "Tears of the Kingdom · Eden Duo",
                target = "target 30 fps",
                lines = listOf(view.lines[0], RunLine("k11mch1 v26.1.0", "warming up", RunState.NOW), view.lines[2]),
                clock = "0:24.4",
                caption = "Warming up k11mch1 v26.1.0. Keep playing in the same area; recording starts at zero.",
                status = "Driver 2 of 3 · warming up",
            ),
            panel,
        )
        val finding = panelCopy(RunPhase.Finding, view, 0)
        assertEquals("looking for the game", finding?.lines?.get(1)?.detail)
        assertEquals("0:30.0", finding?.clock)
        assertEquals(panel?.caption, finding?.caption)
    }

    @Test
    fun showsTheCaptureOnTheBottomScreen() {
        val panel = panelCopy(recording, view, fortyTwoIn)
        assertEquals("27.6 fps so far", panel?.lines?.get(1)?.detail)
        assertEquals("0:42.0", panel?.clock)
        assertEquals("Recording k11mch1 v26.1.0. Keep playing in the same area.", panel?.caption)
        assertEquals("Driver 2 of 3 · warm-up done", panel?.status)
        assertEquals(
            "warming up",
            panelCopy(recording.copy(averageFps = null), view, fortyTwoIn)?.lines?.get(1)?.detail,
        )
        assertEquals(null, panelCopy(RunPhase.Armed, view, 0))
        assertEquals(null, panelCopy(RunPhase.Blocked(Blocker.NO_GAME), view, 0))
        assertEquals(null, panelCopy(RunPhase.Finished(complete), view, 0))
    }
}
