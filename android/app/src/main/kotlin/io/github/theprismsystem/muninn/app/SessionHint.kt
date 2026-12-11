package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.canEnd

private val CHOOSE = Hint("A", "Choose")
private val BACK = Hint("B", "Back")

/** The legend on the Record screens, listing only the actions live on the one showing. */
fun sessionHints(state: SessionState): List<Hint> {
    val session = state.session
    return when {
        session == null && state.setupOpen ->
            listOfNotNull(CHOOSE, BACK, Hint("Start", "Start session").takeIf { state.issues.isEmpty() })
        session == null -> listOf(CHOOSE, BACK)
        session.step is Step.Switch -> listOfNotNull(CHOOSE, Hint("Select", "End session").takeIf { session.canEnd() })
        session.step == Step.Done -> listOf(Hint("A", "Submit"), Hint("X", "Change an answer"))
        else -> listOf(CHOOSE, BACK)
    }
}
