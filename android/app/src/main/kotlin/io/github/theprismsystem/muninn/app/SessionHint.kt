package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.session.Step

private val CHOOSE = Hint("A", "Choose")
private val BACK = Hint("B", "Back")

/** The legend on the Record screens, listing only the actions live on the one showing. */
fun sessionHints(state: SessionState): List<Hint> {
    val session = state.session
    return when {
        session == null && state.setupOpen ->
            listOfNotNull(CHOOSE, BACK, Hint("Start", "Start session").takeIf { state.issues.isEmpty() })
        session == null -> listOf(CHOOSE, BACK)
        session.step is Step.Switch -> listOfNotNull(CHOOSE, selectHint(state))
        session.step is Step.Playing -> listOfNotNull(CHOOSE, BACK, selectHint(state))
        // Back stays put while a capture waits for its answer.
        session.step is Step.Captured -> listOf(CHOOSE)
        else -> listOf(CHOOSE, BACK)
    }
}

private fun selectHint(state: SessionState): Hint? =
    when (sessionKeyAction(KeyEvent.KEYCODE_BUTTON_SELECT, state)) {
        SessionAction.EndEarly -> Hint("Select", "End session")
        SessionAction.AskDiscard -> Hint("Select", "Discard session")
        SessionAction.Discard -> Hint("Select", "Press again to discard")
        else -> null
    }
