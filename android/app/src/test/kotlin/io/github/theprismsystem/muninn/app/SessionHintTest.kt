package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.TypedRun
import org.junit.Test
import kotlin.test.assertEquals

private val INFO =
    SessionInfo("switch", "eden-duo", "alpha-quest", 30.0, "Standard", "Smart", "thor-pro", "Adreno 740", "b", "1")

class SessionHintTest {
    private val choose = Hint("A", "Choose")
    private val back = Hint("B", "Back")
    private val stock = StockDriver("V@0762.10")
    private val k11 = CustomDriver("k11mch1", "v26.1.0")

    private fun session(
        step: Step,
        runs: Int = 0,
    ) = Session(
        id = "id",
        info = INFO,
        order = listOf(stock, k11),
        startTempC = 33.8,
        runs =
            listOf(stock, k11).take(runs).mapIndexed { index, driver ->
                TypedRun(driver, index, 33.8, 36.0, Glitches.NONE, 30.0, null)
            },
        step = step,
    )

    @Test
    fun listsChooseAndBackOnTheRecordScreen() {
        assertEquals(listOf(choose, back), sessionHints(SessionState()))
    }

    @Test
    fun offersOnlyChooseWhileACaptureWaitsForItsAnswer() {
        val capture = RunCapture(33.8, 35.0, emptyList(), gaps = 0)
        assertEquals(listOf(choose), sessionHints(SessionState(session = session(Step.Captured(0, capture)))))
    }

    @Test
    fun offersStartOnlyWhenSetupHasNoIssues() {
        val blocked = SessionState(setupOpen = true, issues = listOf(SetupIssue.PickFan))
        assertEquals(listOf(choose, back), sessionHints(blocked))
        assertEquals(listOf(choose, back, Hint("Start", "Start session")), sessionHints(SessionState(setupOpen = true)))
    }

    @Test
    fun asksThenDiscardsWithSelectBeforeTwoDriversHaveRun() {
        val switching = SessionState(session = session(Step.Switch(1), runs = 1))
        val playing = SessionState(session = session(Step.Playing(0, 33.8)))
        assertEquals(SessionAction.AskDiscard, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_SELECT, switching))
        assertEquals(SessionAction.AskDiscard, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_SELECT, playing))
        assertEquals(
            SessionAction.Discard,
            sessionKeyAction(KeyEvent.KEYCODE_BUTTON_SELECT, switching.copy(confirmingDiscard = true)),
        )
        assertEquals(listOf(choose, Hint("Select", "Discard session")), sessionHints(switching))
        assertEquals(
            listOf(choose, Hint("Select", "Press again to discard")),
            sessionHints(switching.copy(confirmingDiscard = true)),
        )
        assertEquals(listOf(choose, back, Hint("Select", "Discard session")), sessionHints(playing))
    }

    @Test
    fun takesStartOnlyOnAnOpenSetupWithNoSession() {
        val setup = SessionState(setupOpen = true)
        assertEquals(SessionAction.Start, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_START, setup))
        assertEquals(null, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_START, SessionState()))
        assertEquals(
            null,
            sessionKeyAction(KeyEvent.KEYCODE_BUTTON_START, setup.copy(session = session(Step.Switch(0)))),
        )
        assertEquals(null, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_SELECT, SessionState()))
        assertEquals(null, sessionKeyAction(KeyEvent.KEYCODE_BUTTON_A, setup))
        assertEquals(SessionAction.Back, sessionBack(SessionState(session = session(Step.Edit(0), runs = 2))))
        assertEquals(null, sessionBack(SessionState(session = session(Step.Done, runs = 2))))
    }

    @Test
    fun offersEndingOnlyOnceTwoDriversHaveRun() {
        assertEquals(
            listOf(choose, Hint("Select", "End session")),
            sessionHints(SessionState(session = session(Step.Switch(2), runs = 2))),
        )
    }

    @Test
    fun goesBackFromTheNumbers() {
        assertEquals(
            listOf(choose, back),
            sessionHints(SessionState(session = session(Step.Playing(2, 33.8), runs = 2))),
        )
        assertEquals(listOf(choose, back), sessionHints(SessionState(session = session(Step.Edit(0), runs = 2))))
    }

    @Test
    fun choosesARunOrSubmitsWhenDone() {
        assertEquals(
            listOf(choose, back),
            sessionHints(SessionState(session = session(Step.Done, runs = 2))),
        )
    }
}
