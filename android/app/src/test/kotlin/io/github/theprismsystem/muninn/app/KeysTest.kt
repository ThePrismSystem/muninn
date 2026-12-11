package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.K
import io.github.theprismsystem.muninn.results.sample
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val eden = Screen.Player("switch", "eden-duo")
private val xenoblade = Screen.Game("switch", "eden-duo", "xenoblade-chronicles-3")

private fun state(
    vararg stack: Screen,
    focused: String? = null,
    picking: Int? = null,
    onDriver: Boolean = focused != null,
) = AppState(
    data = DataState.Ready(sample, sample = true, lastChecked = null, failure = null),
    group = GpuGroup.ADRENO_740,
    stack = stack.toList(),
    focusedDriver = focused,
    picking = picking,
    bottomScreen = true,
    useSample = true,
    canUseSample = true,
    driverFocused = onDriver,
)

/** The key codes the legend names for each hint key. */
private val codesFor =
    mapOf(
        "X" to listOf(KeyEvent.KEYCODE_BUTTON_X),
        "Y" to listOf(KeyEvent.KEYCODE_BUTTON_Y),
        "L1 R1" to listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1),
    )

class KeysTest {
    @Test
    fun mapsTheShouldersXAndYOnAPlayer() {
        val onEden = state(Screen.Consoles("switch"), eden, focused = K)
        assertEquals(Action.PreviousPlayer, keyAction(KeyEvent.KEYCODE_BUTTON_L1, onEden))
        assertEquals(Action.NextPlayer, keyAction(KeyEvent.KEYCODE_BUTTON_R1, onEden))
        assertEquals(Action.ToConsoles, keyAction(KeyEvent.KEYCODE_BUTTON_X, onEden))
        assertEquals(Action.StartPicking, keyAction(KeyEvent.KEYCODE_BUTTON_Y, onEden))
    }

    @Test
    fun mapsTheShouldersOnAGameAndYOnTheConsoles() {
        val onGame = state(Screen.Consoles("switch"), eden, xenoblade, focused = K)
        assertEquals(Action.PreviousGame, keyAction(KeyEvent.KEYCODE_BUTTON_L1, onGame))
        assertEquals(Action.NextGame, keyAction(KeyEvent.KEYCODE_BUTTON_R1, onGame))
        assertEquals(Action.Open(Screen.Device), keyAction(KeyEvent.KEYCODE_BUTTON_Y, state(Screen.Consoles(null))))
    }

    @Test
    fun consumesXAndYWhenNotLive() {
        // Generic.kcm falls back X to DPAD_CENTER and Y to BACK, so a dead X or Y must still
        // be swallowed or it clicks or goes back.
        val onGame = state(Screen.Consoles("switch"), eden, xenoblade, focused = K)
        assertNull(keyAction(KeyEvent.KEYCODE_BUTTON_X, onGame))
        assertNull(keyAction(KeyEvent.KEYCODE_BUTTON_Y, onGame))
        for (code in listOf(
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
        )) {
            assertTrue(ownsKey(code, onGame))
            assertTrue(ownsKey(code, state(Screen.Data)))
        }
        assertEquals(false, ownsKey(KeyEvent.KEYCODE_DPAD_DOWN, onGame))
        assertEquals(false, ownsKey(KeyEvent.KEYCODE_BUTTON_A, onGame))
    }

    @Test
    fun consumesTheKeysItOwnsAndActsOnlyWhenOnePressesThem() {
        val gate = KeyGate()
        val acted = mutableListOf<Action>()
        val onEden = state(Screen.Consoles("switch"), eden, focused = K)
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_R1, down = true, onEden, acted::add))
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_R1, down = false, onEden, acted::add))
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_X, down = true, state(Screen.Data), acted::add))
        assertEquals(false, gate.onKey(KeyEvent.KEYCODE_DPAD_DOWN, down = true, onEden, acted::add))
        assertEquals(listOf<Action>(Action.NextPlayer), acted)
    }

    @Test
    fun keepsAHeldKeyWhoseFirstPressItTook() {
        val gate = KeyGate()
        val acted = mutableListOf<Action>()
        val picking = state(Screen.Consoles("switch"), eden, focused = K, picking = 2)
        gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = true, picking, acted::add)
        // Held down, A repeats after the pick has opened the game.
        val opened = state(Screen.Consoles("switch"), eden, xenoblade, focused = K)
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = true, opened, acted::add, repeat = true))
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = false, opened, acted::add))
        assertEquals(listOf<Action>(Action.ChoosePick), acted)
    }

    @Test
    fun movesThePickAgainWhileTheDpadIsHeld() {
        val gate = KeyGate()
        val acted = mutableListOf<Action>()
        val picking = state(Screen.Consoles("switch"), eden, focused = K, picking = 2)
        gate.onKey(KeyEvent.KEYCODE_DPAD_DOWN, down = true, picking, acted::add)
        assertTrue(gate.onKey(KeyEvent.KEYCODE_DPAD_DOWN, down = true, picking, acted::add, repeat = true))
        assertEquals(listOf<Action>(Action.MovePick(1), Action.MovePick(1)), acted)
    }

    @Test
    fun pressesAControlOnlyOnTheReleaseOfAPressItSaw() {
        val press = ConfirmPress()
        assertEquals(false, press.completes(down = false))
        assertEquals(false, press.completes(down = true))
        assertEquals(false, press.completes(down = true))
        assertTrue(press.completes(down = false))
        assertEquals(false, press.completes(down = false))
        press.completes(down = true)
        press.cancel()
        assertEquals(false, press.completes(down = false))
    }

    @Test
    fun forgetsAPressWhoseReleaseNeverCame() {
        val gate = KeyGate()
        val picking = state(Screen.Consoles("switch"), eden, focused = K, picking = 2)
        gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = true, picking, act = {})
        // The release went elsewhere; the next press of A belongs to Compose, and so does its release.
        val opened = state(Screen.Consoles("switch"), eden, xenoblade, focused = K)
        assertEquals(false, gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = true, opened, act = {}))
        assertEquals(false, gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = false, opened, act = {}))
    }

    @Test
    fun keepsTheReleaseOfAKeyWhosePressItTook() {
        val gate = KeyGate()
        val acted = mutableListOf<Action>()
        val picking = state(Screen.Consoles("switch"), eden, focused = K, picking = 2)
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = true, picking, acted::add))
        assertEquals(listOf<Action>(Action.ChoosePick), acted)
        // The pick opened the game, so A no longer belongs to the app; its release still does.
        val opened = state(Screen.Consoles("switch"), eden, xenoblade, focused = K)
        assertTrue(gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = false, opened, acted::add))
        assertEquals(false, gate.onKey(KeyEvent.KEYCODE_BUTTON_A, down = false, opened, acted::add))
        assertEquals(listOf<Action>(Action.ChoosePick), acted)
    }

    @Test
    fun drivesThePickWithTheDpadAndA() {
        val picking = state(Screen.Consoles("switch"), eden, focused = K, picking = 3)
        assertEquals(Action.MovePick(-1), keyAction(KeyEvent.KEYCODE_DPAD_UP, picking))
        assertEquals(Action.MovePick(1), keyAction(KeyEvent.KEYCODE_DPAD_DOWN, picking))
        assertEquals(Action.ChoosePick, keyAction(KeyEvent.KEYCODE_BUTTON_A, picking))
        assertEquals(Action.ChoosePick, keyAction(KeyEvent.KEYCODE_DPAD_CENTER, picking))
        assertTrue(ownsKey(KeyEvent.KEYCODE_DPAD_DOWN, picking))
        assertNull(keyAction(KeyEvent.KEYCODE_DPAD_DOWN, state(Screen.Consoles("switch"), eden, focused = K)))
    }

    @Test
    fun listsAPlayersLiveActions() {
        assertEquals(
            listOf(Hint("A", "Release page"), Hint("X", "Console"), Hint("L1 R1", "Player"), Hint("Y", "Pick a game")),
            hints(state(Screen.Consoles("switch"), eden, focused = K)),
        )
        assertEquals(
            listOf(Hint("X", "Console"), Hint("L1 R1", "Player"), Hint("Y", "Pick a game")),
            hints(state(Screen.Consoles("switch"), eden, focused = "stock")),
        )
        assertEquals(
            listOf(Hint("A", "Release page"), Hint("X", "Console"), Hint("Y", "Pick a game")),
            hints(
                state(Screen.Consoles("wii"), Screen.Player("wii", "dolphin"), focused = "purple-turnip@T22"),
            ).filter {
                it.key !=
                    "B"
            },
        )
    }

    @Test
    fun namesTheReleasePageOnlyWhileADriverHasFocus() {
        assertEquals(
            listOf(Hint("X", "Console"), Hint("L1 R1", "Player"), Hint("Y", "Pick a game")),
            hints(state(Screen.Consoles("switch"), eden, focused = K, onDriver = false)),
        )
        assertEquals(
            listOf(Hint("A", "Open game"), Hint("B", "Cancel")),
            hints(state(Screen.Consoles("switch"), eden, focused = K, picking = 2)),
        )
    }

    @Test
    fun namesThePlayerBackLeadsTo() {
        assertEquals(
            listOf(Hint("A", "Release page"), Hint("B", "Back to Eden Duo"), Hint("L1 R1", "Game")),
            hints(state(Screen.Consoles("switch"), eden, xenoblade, focused = K)),
        )
        assertEquals(
            listOf(Hint("A", "Open game"), Hint("B", "Cancel")),
            hints(state(Screen.Consoles("switch"), eden, focused = K, picking = 0)),
        )
    }

    @Test
    fun listsBackOnTheConsolesOnlyWhenThereIsSomewhereToGo() {
        assertEquals(listOf(Hint("A", "Open"), Hint("Y", "Change device")), hints(state(Screen.Consoles(null))))
        assertEquals(
            listOf(Hint("A", "Open"), Hint("B", "Back"), Hint("Y", "Change device")),
            hints(state(Screen.Data, Screen.Consoles(null))),
        )
    }

    @Test
    fun offersARetryOnlyWhenOneCanHelp() {
        fun failed(failure: Failure) = state(Screen.Consoles("switch"), eden).copy(data = DataState.Failed(failure))
        assertEquals(listOf(Hint("A", "Try again")), hints(failed(Failure.UNREACHABLE)))
        assertEquals(listOf(Hint("A", "Try again")), hints(failed(Failure.BAD_DATA)))
        assertEquals(listOf(Hint("A", "Get the update")), hints(failed(Failure.NEWER_FORMAT)))
        assertEquals(emptyList(), hints(state(Screen.Consoles(null)).copy(data = DataState.Loading)))
        assertNull(keyAction(KeyEvent.KEYCODE_BUTTON_X, failed(Failure.UNREACHABLE)))
        assertEquals(
            listOf(Hint("A", "Select"), Hint("B", "Back")),
            hints(failed(Failure.UNREACHABLE).copy(stack = listOf(eden, Screen.Data))),
        )
    }

    @Test
    fun offersNothingToOpenWhenTheGroupHasNoResults() {
        val lite = state(Screen.Consoles(null)).copy(group = GpuGroup.ADRENO_650)
        val empty =
            lite.copy(
                data =
                    DataState.Ready(
                        sample.copy(dataset = sample.dataset.copy(results = emptyList())),
                        true,
                        null,
                        null,
                    ),
            )
        assertEquals(listOf(Hint("Y", "Change device")), hints(empty))
        assertEquals(listOf(Hint("A", "Open"), Hint("Y", "Change device")), hints(lite))
    }

    @Test
    fun listsTheChoicesOnTheOtherScreens() {
        assertEquals(listOf(Hint("A", "Choose"), Hint("B", "Back")), hints(state(Screen.Consoles(null), Screen.Device)))
        assertEquals(
            listOf(Hint("A", "Open game"), Hint("B", "Back")),
            hints(state(Screen.Consoles("switch"), eden, Screen.Games("switch", "eden-duo", K))),
        )
        assertEquals(
            listOf(Hint("A", "Release page"), Hint("B", "Back"), Hint("L1 R1", "Game")),
            hints(
                state(Screen.Consoles("switch"), eden, Screen.Games("switch", "eden-duo", K), xenoblade, focused = K),
            ),
        )
    }

    @Test
    fun listsNoActionTheKeysDontTakeAndNoKeyActionTheLegendHides() {
        val screens =
            listOf(
                state(Screen.Consoles(null)),
                state(Screen.Consoles("switch"), eden, focused = K),
                state(Screen.Consoles("switch"), eden, focused = "stock"),
                state(Screen.Consoles("switch"), eden, xenoblade, focused = K),
                state(Screen.Consoles("switch"), eden, Screen.Games("switch", "eden-duo", K)),
                state(Screen.Consoles(null), Screen.Device),
                state(Screen.Consoles(null), Screen.Data),
                state(Screen.Consoles("switch"), eden, focused = K, picking = 0),
            )
        for (screen in screens) {
            val listed = hints(screen).map { it.key }.toSet()
            for ((key, codes) in codesFor) {
                val live = codes.any { keyAction(it, screen) != null }
                assertEquals(live, key in listed, "$key on ${screen.stack.last()} (picking ${screen.picking})")
            }
        }
    }
}
