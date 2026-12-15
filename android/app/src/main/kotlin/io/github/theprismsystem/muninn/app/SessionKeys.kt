package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.canEnd

/** Keys the Record screens own: Start starts, and Select ends a session or throws it away. */
private val SESSION_KEYS = setOf(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT)

/** What one of the Record screens' keys does now, or null when it does nothing here. */
fun sessionKeyAction(
    keyCode: Int,
    state: SessionState,
): SessionAction? {
    val session = state.session
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_START ->
            SessionAction.Start.takeIf { session == null && state.setupOpen && state.issues.isEmpty() }
        KeyEvent.KEYCODE_BUTTON_SELECT -> session?.let { selectAction(it, state.confirmingDiscard) }
        else -> null
    }
}

/**
 * Select once two drivers have run ends the session on the switch screen. Before that it
 * throws the session away, on a second press, from the switch or numbers screen.
 */
private fun selectAction(
    session: Session,
    confirming: Boolean,
): SessionAction? {
    val step = session.step
    return when {
        session.canEnd() -> SessionAction.EndEarly.takeIf { step is Step.Switch }
        step !is Step.Switch && step !is Step.Playing -> null
        confirming -> SessionAction.Discard
        else -> SessionAction.AskDiscard
    }
}

/**
 * Routes a key to the Record screens while one is on top: true when they take it. They take
 * their keys whether or not the key does anything, and act once, on the [press] (a key going
 * down that isn't a repeat).
 */
fun routeSessionKey(
    keyCode: Int,
    press: Boolean,
    onRecord: Boolean,
    state: SessionState,
    act: (SessionAction) -> Unit,
): Boolean {
    val owned = onRecord && keyCode in SESSION_KEYS
    if (owned && press) sessionKeyAction(keyCode, state)?.let(act)
    return owned
}

/** Back inside a session or setup, or null when Back should leave the Record screen. */
fun sessionBack(state: SessionState): SessionAction? {
    val step = state.session?.step
    return when {
        state.session == null && state.setupOpen -> SessionAction.CloseSetup
        step is Step.Playing || step is Step.Edit -> SessionAction.Back
        step is Step.Captured -> SessionAction.Stay
        else -> null
    }
}
