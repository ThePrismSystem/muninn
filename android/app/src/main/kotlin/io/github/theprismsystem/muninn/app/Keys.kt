package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.results.playersOf

/** Keys the app always takes: Generic.kcm falls back X to DPAD_CENTER and Y to BACK, so a
 *  dead X or Y left to the system would click or go back. */
private val ALWAYS_OWNED =
    setOf(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)

/** While the bottom screen picks a game, the D-pad and A drive the pick, not the top screen's focus. */
private val PICK_KEYS =
    setOf(
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A,
    )

/** Whether the app consumes this key, live or not. A, B and the D-pad otherwise stay with
 *  Compose focus and the system's Back handling. */
fun ownsKey(
    keyCode: Int,
    state: AppState,
): Boolean = keyCode in ALWAYS_OWNED || (state.picking != null && keyCode in PICK_KEYS)

/**
 * Routes the controller's keys to the app. It also keeps the release of any key whose press
 * it took: A that chooses a pick opens a game, and its release must not then press the row
 * that takes focus there.
 */
class KeyGate {
    private val held = mutableSetOf<Int>()

    /** Handles one key event: true when the app consumes it, acting once on the press. */
    fun onKey(
        keyCode: Int,
        down: Boolean,
        state: AppState,
        act: (Action) -> Unit,
        repeat: Boolean = false,
    ): Boolean {
        val owned = ownsKey(keyCode, state)
        // A key whose press the app took stays the app's while held and through its release, even
        // once that press has changed the screen.
        val taken = keyCode in held && (repeat || !down)
        when {
            !down -> held -= keyCode
            owned -> held += keyCode
            !repeat -> held -= keyCode
        }
        if (down && owned) keyAction(keyCode, state)?.let(act)
        return owned || taken
    }
}

/** The action a key takes on the current screen, or null when it takes none here. */
fun keyAction(
    keyCode: Int,
    state: AppState,
): Action? =
    when {
        state.picking != null -> pickAction(keyCode)
        state.results == null -> null
        else -> screenAction(keyCode, state)
    }

private fun pickAction(keyCode: Int): Action? =
    when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> Action.MovePick(-1)
        KeyEvent.KEYCODE_DPAD_DOWN -> Action.MovePick(1)
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> Action.ChoosePick
        else -> null
    }

private fun screenAction(
    keyCode: Int,
    state: AppState,
): Action? {
    val live = liveKeys(state)
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_X -> live.x
        KeyEvent.KEYCODE_BUTTON_Y -> live.y
        KeyEvent.KEYCODE_BUTTON_L1 -> live.shoulders?.first
        KeyEvent.KEYCODE_BUTTON_R1 -> live.shoulders?.second
        else -> null
    }
}

/** What X, Y and the shoulders do on the screen on top, shared by the keys and the legend. */
internal data class LiveKeys(
    val x: Action? = null,
    val y: Action? = null,
    val shoulders: Pair<Action, Action>? = null,
)

internal fun liveKeys(state: AppState): LiveKeys {
    val result = state.topResult
    return when (state.top) {
        is Screen.Consoles ->
            LiveKeys(
                x = comparableConsole(state)?.let { Action.Open(Screen.ConsoleGames(it, game = null)) },
                y = Action.Open(Screen.Device),
            )
        is Screen.Player ->
            LiveKeys(
                x = Action.ToConsoles,
                y = Action.StartPicking.takeIf { result?.games?.isNotEmpty() == true },
                shoulders = (Action.PreviousPlayer to Action.NextPlayer).takeIf { tabCount(state) > 1 },
            )
        is Screen.Game ->
            LiveKeys(
                x = Action.ComparePlayers.takeIf { canCompare(state) },
                shoulders =
                    (Action.PreviousGame to Action.NextGame).takeIf {
                        (
                            result?.games?.size
                                ?: 0
                        ) >
                            1
                    },
            )
        else -> LiveKeys()
    }
}

private fun tabCount(state: AppState): Int {
    val data = state.results
    val console = state.top.playerKey?.first
    return if (data == null || console == null) 0 else playersOf(data, state.group, console).size
}

/** A control's confirm key (A, the D-pad center or Enter): it presses on a release, and only
 *  after the press went down on that control. */
class ConfirmPress {
    private var held = false

    /** Records the key going down or up; true when this release completes a press. */
    fun completes(down: Boolean): Boolean {
        val pressed = held && !down
        held = down
        return pressed
    }

    /** Forgets a press, as when focus leaves the control before the key comes up. */
    fun cancel() {
        held = false
    }
}
