package io.github.theprismsystem.muninn.app

import android.view.KeyEvent
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.results.UTC
import io.github.theprismsystem.muninn.results.sample
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val TEARS = "tears-of-the-kingdom"
private const val XENOBLADE = "xenoblade-chronicles-3"
private val SWITCH = Screen.Consoles("switch")
private val EDEN = Screen.Player("switch", "eden-duo")

private fun game(
    player: String,
    game: String = TEARS,
) = Screen.Game("switch", player, game)

private fun compare(
    player: String? = null,
    game: String = TEARS,
) = Screen.Compare("switch", game, player)

private fun state(
    vararg stack: Screen,
    data: ResultsData = sample,
) = AppState(
    data = DataState.Ready(data, sample = true, lastChecked = null, failure = null),
    group = GpuGroup.ADRENO_740,
    stack = stack.toList(),
    focusedDriver = null,
    picking = null,
    bottomScreen = true,
    useSample = true,
    canUseSample = true,
)

private fun AppState.press(keyCode: Int): AppState = keyAction(keyCode, this)?.let { after(it, UTC) } ?: this

private fun AppState.acts(vararg actions: Action): AppState =
    actions.fold(this) { now, action -> now.after(action, UTC) }

/** The sample without the results [drop] picks. */
private fun without(drop: (PlayerResult) -> Boolean) =
    sample.copy(dataset = sample.dataset.copy(results = sample.dataset.results.filterNot(drop)))

private fun AppState.refreshed(data: ResultsData) =
    showing(DataState.Ready(data, sample = true, lastChecked = null, failure = null), UTC)

class CompareNavigationTest {
    @Test
    fun opensTheFocusedConsolesGamesWithX() {
        val wii = state(Screen.Consoles("wii")).press(KeyEvent.KEYCODE_BUTTON_X)
        assertEquals(listOf(Screen.Consoles("wii"), Screen.ConsoleGames("wii", null)), wii.stack)
        val first = state(Screen.Consoles(null)).press(KeyEvent.KEYCODE_BUTTON_X)
        assertEquals(Screen.ConsoleGames("switch", null), first.top)
    }

    @Test
    fun comparesAGameAndComesBackToItsRow() {
        val compared = state(SWITCH, Screen.ConsoleGames("switch", null)).acts(Action.CompareGame(TEARS))
        assertEquals(listOf(SWITCH, Screen.ConsoleGames("switch", TEARS), compare()), compared.stack)
        assertEquals(Screen.ConsoleGames("switch", TEARS), compared.acts(Action.Back).top)
    }

    @Test
    fun comparesFromAGameThatOtherPlayersHaveToo() {
        val onGame = state(SWITCH, EDEN, game("eden-duo"))
        assertEquals(
            listOf(SWITCH, EDEN, game("eden-duo"), compare("eden-duo")),
            onGame.press(KeyEvent.KEYCODE_BUTTON_X).stack,
        )
    }

    @Test
    fun offersNoComparisonForAGameOnePlayerHas() {
        val alone = state(SWITCH, EDEN, game("eden-duo", XENOBLADE))
        assertNull(keyAction(KeyEvent.KEYCODE_BUTTON_X, alone))
        assertEquals(null, hints(alone).find { it.key == "X" })
        assertEquals(alone, alone.acts(Action.ComparePlayers))
    }

    @Test
    fun selectsAPlayerWithoutLeavingTheScreen() {
        val selected = state(SWITCH, compare()).acts(Action.SelectPlayer("eden-duo"))
        assertEquals(listOf(SWITCH, compare("eden-duo")), selected.stack)
        assertEquals(state(SWITCH), state(SWITCH).acts(Action.SelectPlayer("eden-duo")))
    }

    @Test
    fun opensAPlayersGameAndComesBackToThatPlayer() {
        val opened = state(SWITCH, compare("eden-duo")).acts(Action.OpenCompared("eden-duo"))
        assertEquals(listOf(SWITCH, compare("eden-duo"), game("eden-duo")), opened.stack)
        assertEquals("k11mch1@v26.1.0", opened.focusedDriver)
        assertEquals(compare("eden-duo"), opened.acts(Action.Back).top)
    }

    @Test
    fun selectsThePlayerItOpens() {
        val opened = state(SWITCH, compare()).acts(Action.OpenCompared("cherry-native"))
        assertEquals(listOf(SWITCH, compare("cherry-native"), game("cherry-native")), opened.stack)
    }

    @Test
    fun goesBackToTheGameItCameFrom() {
        val back = state(SWITCH, EDEN, game("eden-duo"), compare("eden-duo")).acts(Action.OpenCompared("eden-duo"))
        assertEquals(listOf(SWITCH, EDEN, game("eden-duo")), back.stack)
        assertEquals("k11mch1@v26.1.0", back.focusedDriver)
    }

    @Test
    fun keepsOneComparisonHoweverLongTheOwnerGoesRound() {
        val start = state(SWITCH, EDEN, game("eden-duo"), compare("eden-duo"))
        val round =
            start.acts(
                Action.OpenCompared("asterwake"),
                Action.ComparePlayers,
                Action.OpenCompared("cherry-native"),
                Action.ComparePlayers,
            )
        assertEquals(listOf(SWITCH, EDEN, game("eden-duo"), compare("cherry-native")), round.stack)
        val other = start.acts(Action.OpenCompared("asterwake"), Action.NextGame, Action.ComparePlayers)
        assertEquals(4, other.stack.size)
    }

    @Test
    fun keepsTheScreensWhileNewDataStillHasThem() {
        val open = state(SWITCH, Screen.ConsoleGames("switch", TEARS), compare("eden-duo"))
        assertEquals(open.stack, open.refreshed(sample).stack)
        val withoutEden = open.refreshed(without { it.player == "eden-duo" })
        assertEquals(open.stack, withoutEden.stack)
        assertEquals("asterwake", selectedPlayer(withoutEden)?.player)
    }

    @Test
    fun returnsToTheConsolesWhenNewDataHasLostTheGame() {
        val open = state(SWITCH, Screen.ConsoleGames("switch", TEARS), compare("eden-duo"))
        assertEquals(listOf(Screen.Consoles(null)), open.refreshed(without { it.console == "switch" }).stack)
        val onlyOdyssey = without { it.player != "peanuts-native" }
        assertEquals(listOf(Screen.Consoles(null)), open.refreshed(onlyOdyssey).stack)
    }

    @Test
    fun selectsTheFirstPlayerUntilOneIsPicked() {
        assertEquals("asterwake", selectedPlayer(state(SWITCH, compare()))?.player)
        assertEquals("cherry-native", selectedPlayer(state(SWITCH, compare("cherry-native")))?.player)
        assertNull(selectedPlayer(state(SWITCH)))
    }

    @Test
    fun leavesTheOtherKeysAlone() {
        val screens = listOf(state(SWITCH, Screen.ConsoleGames("switch", null)), state(SWITCH, compare()))
        val keys =
            listOf(
                KeyEvent.KEYCODE_BUTTON_X,
                KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_L1,
                KeyEvent.KEYCODE_BUTTON_R1,
            )
        screens.forEach { screen -> keys.forEach { assertNull(keyAction(it, screen)) } }
    }

    @Test
    fun listsTheLiveKeys() {
        val back = Hint("B", "Back")
        assertEquals(listOf(Hint("A", "Open"), back), hints(state(SWITCH, Screen.ConsoleGames("switch", null))))
        val compared = state(SWITCH, compare()).acts(Action.SelectPlayer("eden-duo"))
        assertEquals(listOf(Hint("A", "Open Eden Duo"), back), hints(compared))
        assertEquals(listOf(back), hints(compared.acts(Action.LeaveDrivers)))
        assertEquals(
            listOf(Hint("B", "Back to Eden Duo"), Hint("X", "Compare players"), Hint("L1 R1", "Game")),
            hints(state(SWITCH, EDEN, game("eden-duo"))),
        )
    }

    @Test
    fun tellsTheBottomScreenWhatToSay() {
        val games = state(SWITCH, Screen.ConsoleGames("switch", null))
        assertEquals("Pick a game to compare its players.", bottomPrompt(games))
        assertEquals("Open a player to see every driver tested in it.", bottomPrompt(state(SWITCH, compare())))
        assertNull(bottomPrompt(state(SWITCH)))
        assertNull(focusedPanel(state(SWITCH, compare()), UTC))
    }
}
