package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.results.compareView
import io.github.theprismsystem.muninn.results.homeView
import io.github.theprismsystem.muninn.results.playersWith
import java.time.ZoneOffset

/** The console whose games X compares: the one in focus, or the first. Null without results. */
internal fun comparableConsole(state: AppState): String? {
    val sections = state.results?.let { homeView(it, state.group) }.orEmpty()
    val focused = (state.top as? Screen.Consoles)?.console
    return (sections.find { it.console == focused } ?: sections.firstOrNull())?.console
}

/** Whether another player has the game on top, so there is something to compare it with. */
fun canCompare(state: AppState): Boolean {
    val data = state.results
    val game = state.top as? Screen.Game
    return data != null && game != null && playersWith(data, state.group, game.console, game.game) > 1
}

/** A player as the comparison on top lists it. */
data class SelectedPlayer(
    val player: String,
    val name: String,
)

/** The comparison's selected player: the one picked while it still has the game, else the first. */
fun selectedPlayer(state: AppState): SelectedPlayer? {
    val data = state.results
    val screen = state.top as? Screen.Compare
    // The zone only dates the top runs, which this leaves out.
    val view =
        if (data == null || screen == null) {
            null
        } else {
            compareView(data, state.group, screen.console, screen.game, ZoneOffset.UTC)
        }
    return view
        ?.let { found -> found.players.find { it.player == screen?.player } ?: found.players.first() }
        ?.let { SelectedPlayer(it.player, it.name) }
}

/** What the bottom screen says on a comparison screen; null anywhere else. */
fun bottomPrompt(state: AppState): String? =
    when (state.top) {
        is Screen.ConsoleGames -> "Pick a game to compare its players."
        is Screen.Compare -> "Open a player to see every driver tested in it."
        else -> null
    }
