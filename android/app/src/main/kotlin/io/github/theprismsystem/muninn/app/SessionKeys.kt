package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.canEnd

/** Keys the Record screens own: Start starts, Select ends, X changes an answer. */
private val SESSION_KEYS =
    setOf(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_X)

/** What one of the Record screens' keys does now, or null when it does nothing here. */
fun sessionKeyAction(
    keyCode: Int,
    state: SessionState,
): SessionAction? {
    val session = state.session
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_START ->
            SessionAction.Start.takeIf { session == null && state.setupOpen && state.issues.isEmpty() }
        KeyEvent.KEYCODE_BUTTON_SELECT ->
            SessionAction.EndEarly.takeIf {
                session?.step is Step.Switch &&
                    session.canEnd()
            }
        KeyEvent.KEYCODE_BUTTON_X -> SessionAction.ChangeAnswer(0).takeIf { session?.step == Step.Done }
        else -> null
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
        else -> null
    }
}
