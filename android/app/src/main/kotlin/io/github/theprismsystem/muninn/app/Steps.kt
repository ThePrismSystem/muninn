package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.results.STOCK
import io.github.theprismsystem.muninn.results.gameView
import io.github.theprismsystem.muninn.results.playerView
import io.github.theprismsystem.muninn.results.playersOf
import io.github.theprismsystem.muninn.results.titleOrder
import java.time.ZoneId

/** Focuses the top screen's first driver: a player's or game's first row, or the panel's driver. */
internal fun AppState.focused(zone: ZoneId): AppState = copy(focusedDriver = topDrivers(zone).firstOrNull())

/** The drivers the top screen lists, in order. */
internal fun AppState.topDrivers(zone: ZoneId): List<String> {
    val data = results
    val result = topResult
    val screen = top
    return when {
        screen is Screen.Games -> listOf(screen.driver)
        data == null || result == null -> emptyList()
        screen is Screen.Player ->
            playerView(data, result, zone).let { view ->
                view.splits.map { it.driver } + view.unranked.map { it.driver }
            }
        screen is Screen.Game ->
            gameView(data, result, screen.game, zone).let { view ->
                view.rows.map { it.driver } + view.unranked.map { it.driver }
            }
        else -> emptyList()
    }
}

internal fun AppState.open(
    screen: Screen,
    zone: ZoneId,
): AppState = copy(stack = stack + screen, picking = null).focused(zone)

/** Moves through the top player's tabs, numbered games or picker; nothing away from a player. */
internal fun AppState.step(
    action: Action.Step,
    zone: ZoneId,
): AppState {
    val data = results
    val result = topResult
    return if (data == null ||
        result == null
    ) {
        this
    } else {
        Steps(this, data, titleOrder(data, result).map { it.game }, zone).take(action)
    }
}

/** The step actions for the player on screen, whose games are in title order. */
private class Steps(
    private val state: AppState,
    private val data: ResultsData,
    private val games: List<String>,
    private val zone: ZoneId,
) {
    fun take(action: Action.Step): AppState =
        when (val screen = state.top) {
            is Screen.Player -> onPlayer(screen, action)
            is Screen.Game -> onGame(screen, action)
            is Screen.Games ->
                if (action is Action.PickGame) {
                    opened(
                        screen.console,
                        screen.player,
                        action.game,
                    )
                } else {
                    state
                }
            else -> state
        }

    private fun onPlayer(
        screen: Screen.Player,
        action: Action.Step,
    ): AppState =
        when (action) {
            Action.PreviousPlayer -> player(screen, -1)
            Action.NextPlayer -> player(screen, 1)
            is Action.SwitchPlayer -> switchTo(screen, action.player)
            Action.StartPicking -> startPicking(screen)
            is Action.MovePick ->
                state.picking?.let { state.copy(picking = (it + action.by).coerceIn(0, games.lastIndex)) }
                    ?: state
            Action.ChoosePick ->
                state.picking
                    ?.let { games.getOrNull(it) }
                    ?.let { state.open(Screen.Game(screen.console, screen.player, it), zone) } ?: state
            is Action.PickGame -> opened(screen.console, screen.player, action.game)
            Action.PreviousGame, Action.NextGame -> state
        }

    private fun onGame(
        screen: Screen.Game,
        action: Action.Step,
    ): AppState =
        when (action) {
            Action.PreviousGame -> game(screen, -1)
            Action.NextGame -> game(screen, 1)
            is Action.PickGame -> if (action.game in games) replaced(screen.copy(game = action.game)) else state
            else -> state
        }

    private fun opened(
        console: String,
        player: String,
        game: String,
    ): AppState = if (game in games) state.open(Screen.Game(console, player, game), zone) else state

    private fun replaced(screen: Screen) = state.copy(stack = state.stack.dropLast(1) + screen).focused(zone)

    private fun player(
        screen: Screen.Player,
        by: Int,
    ): AppState {
        val tabs = playersOf(data, state.group, screen.console).map { it.player }
        return tabs.getOrNull(tabs.indexOf(screen.player) + by)?.let { replaced(screen.copy(player = it)) } ?: state
    }

    private fun switchTo(
        screen: Screen.Player,
        player: String,
    ): AppState =
        if (playersOf(data, state.group, screen.console).any { it.player == player }) {
            replaced(screen.copy(player = player))
        } else {
            state
        }

    private fun game(
        screen: Screen.Game,
        by: Int,
    ): AppState = games.getOrNull(games.indexOf(screen.game) + by)?.let { replaced(screen.copy(game = it)) } ?: state

    private fun startPicking(screen: Screen.Player): AppState =
        when {
            games.isEmpty() -> state
            state.bottomScreen -> state.copy(picking = 0)
            else -> state.open(Screen.Games(screen.console, screen.player, state.focusedDriver ?: STOCK), zone)
        }
}
