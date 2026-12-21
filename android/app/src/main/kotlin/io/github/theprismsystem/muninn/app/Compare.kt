package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.results.gameChoices
import io.github.theprismsystem.muninn.results.playersWith
import java.time.ZoneId

/** Whether new data still has what a comparison screen shows. */
internal fun AppState.stillCompares(
    screen: Screen,
    data: ResultsData,
): Boolean =
    when (screen) {
        is Screen.ConsoleGames -> !gameChoices(data, group, screen.console).isEmpty
        is Screen.Compare -> playersWith(data, group, screen.console, screen.game) > 0
        else -> true
    }

/** Returns to the comparison already open with [screen] in its place, or opens it on top. */
private fun AppState.showComparison(
    screen: Screen.Compare,
    zone: ZoneId,
): AppState {
    val under = stack.takeWhile { it !is Screen.Compare }
    return copy(stack = under + screen, picking = null).focused(zone)
}

private fun AppState.compareGame(
    game: String,
    zone: ZoneId,
): AppState {
    val games = top as? Screen.ConsoleGames ?: return this
    return copy(stack = stack.dropLast(1) + games.copy(game = game))
        .showComparison(Screen.Compare(games.console, game, player = null), zone)
}

private fun AppState.comparePlayers(zone: ZoneId): AppState {
    val game = (top as? Screen.Game)?.takeIf { canCompare(this) } ?: return this
    return showComparison(Screen.Compare(game.console, game.game, game.player), zone)
}

private fun AppState.selectPlayer(player: String): AppState {
    val compare = top as? Screen.Compare ?: return this
    return copy(stack = stack.dropLast(1) + compare.copy(player = player), driverFocused = true)
}

/** The player's game: back to it when the comparison was opened from there. */
private fun AppState.openCompared(
    player: String,
    zone: ZoneId,
): AppState {
    val compare = top as? Screen.Compare ?: return this
    val game = Screen.Game(compare.console, player, compare.game)
    val under = stack.dropLast(1)
    return if (under.lastOrNull() == game) {
        copy(stack = under).focused(zone)
    } else {
        selectPlayer(player).open(game, zone)
    }
}

internal fun AppState.compare(
    action: Action.Compare,
    zone: ZoneId,
): AppState =
    when (action) {
        is Action.CompareGame -> compareGame(action.game, zone)
        Action.ComparePlayers -> comparePlayers(zone)
        is Action.SelectPlayer -> selectPlayer(action.player)
        is Action.OpenCompared -> openCompared(action.player, zone)
    }
