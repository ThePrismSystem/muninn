package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.K
import io.github.theprismsystem.muninn.results.sample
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
import kotlin.test.assertFalse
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
        assertEquals(
            listOf(Hint("A", "Open"), Hint("X", "Compare by game"), Hint("Y", "Change device")),
            hints(state(Screen.Consoles(null))),
        )
        assertEquals(
            listOf(Hint("A", "Open"), Hint("B", "Back"), Hint("X", "Compare by game"), Hint("Y", "Change device")),
            hints(state(Screen.Data, Screen.Consoles(null))),
        )
    }

    @Test
    fun offersSelectAndBackOnDebugInfo() {
        assertEquals(
            listOf(Hint("A", "Select"), Hint("B", "Back")),
            hints(state(Screen.Consoles(null), Screen.Data, Screen.Debug)),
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
        assertNull(keyAction(KeyEvent.KEYCODE_BUTTON_X, empty))
        assertEquals(
            listOf(Hint("A", "Open"), Hint("X", "Compare by game"), Hint("Y", "Change device")),
            hints(lite),
        )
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

    @Test
    fun givesTheRecordScreensStartSelectAndX() {
        val acted = mutableListOf<SessionAction>()
        val setup = SessionState(setupOpen = true)

        fun route(
            keyCode: Int,
            state: SessionState,
            onRecord: Boolean = true,
            down: Boolean = true,
        ) = routeSessionKey(keyCode, press = down, onRecord = onRecord, state = state, act = { acted += it })

        assertTrue(route(KeyEvent.KEYCODE_BUTTON_START, setup))
        assertEquals(listOf<SessionAction>(SessionAction.Start), acted)
        assertTrue(route(KeyEvent.KEYCODE_BUTTON_START, setup, down = false))
        assertEquals(1, acted.size)
        assertTrue(route(KeyEvent.KEYCODE_BUTTON_START, setup.copy(issues = listOf(SetupIssue.PickFan))))
        assertEquals(1, acted.size)
        assertFalse(route(KeyEvent.KEYCODE_BUTTON_START, setup, onRecord = false))
        assertFalse(route(KeyEvent.KEYCODE_BUTTON_A, setup))
        assertEquals(1, acted.size)
    }

    @Test
    fun endsASessionWithSelectAndLeavesXAlone() {
        val acted = mutableListOf<SessionAction>()
        val stock = StockDriver("V@0762.10")
        val k11 = CustomDriver("k11mch1", "v26.1.0")
        val runs =
            listOf(stock, k11).mapIndexed {
                index,
                driver,
                ->
                TypedRun(driver, index, 33.8, 36.0, Glitches.NONE, 30.0, null)
            }
        val info =
            SessionInfo(
                "switch",
                "eden-duo",
                "alpha-quest",
                30.0,
                "Standard",
                "Smart",
                "thor-pro",
                "Adreno 740",
                "b",
                "1",
            )
        val switching = Session("id", info, listOf(stock, k11, stock), 33.8, runs, Step.Switch(2))
        val act = { action: SessionAction -> acted += action }
        val done = SessionState(session = switching.copy(step = Step.Done))
        routeSessionKey(KeyEvent.KEYCODE_BUTTON_SELECT, true, true, SessionState(session = switching), act)
        routeSessionKey(KeyEvent.KEYCODE_BUTTON_X, true, true, SessionState(session = switching), act)
        // Done changes an answer from the run's own row, so X is left to the results screens.
        assertFalse(routeSessionKey(KeyEvent.KEYCODE_BUTTON_X, true, true, done, act))
        assertEquals(listOf<SessionAction>(SessionAction.EndEarly), acted)
    }

    @Test
    fun stepsBackInsideASessionBeforeLeavingRecord() {
        assertEquals(SessionAction.CloseSetup, sessionBack(SessionState(setupOpen = true)))
        assertEquals(null, sessionBack(SessionState()))
        val info =
            SessionInfo(
                "switch",
                "eden-duo",
                "alpha-quest",
                30.0,
                "Standard",
                "Smart",
                "thor-pro",
                "Adreno 740",
                "b",
                "1",
            )
        val playing = Session("id", info, listOf(StockDriver("V@0762.10")), 33.8, emptyList(), Step.Playing(0, 33.8))
        assertEquals(SessionAction.Back, sessionBack(SessionState(session = playing)))
        assertEquals(null, sessionBack(SessionState(session = playing.copy(step = Step.Switch(0)))))
        val captured = playing.copy(step = Step.Captured(0, RunCapture(33.8, 35.0, emptyList(), gaps = 0)))
        assertEquals(SessionAction.Stay, sessionBack(SessionState(session = captured)))
    }
}
