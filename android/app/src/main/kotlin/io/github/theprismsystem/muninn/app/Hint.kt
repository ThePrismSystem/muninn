package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.results.driverName
import io.github.theprismsystem.muninn.results.homeView
import io.github.theprismsystem.muninn.results.playerOf

/** One entry in the face-button legend: the key cap and what it does here. */
data class Hint(
    val key: String,
    val label: String,
)

private val BACK = Hint("B", "Back")
private val RETRY = Hint("A", "Try again")

/** A newer scoring format needs a newer app; trying again can't help. */
private val UPDATE = Hint("A", "Get the update")

/** The legend for the current screen, listing only the actions live on it. */
fun hints(state: AppState): List<Hint> =
    when {
        state.picking != null -> listOf(Hint("A", "Open game"), Hint("B", "Cancel"))
        state.top == Screen.Data || state.top == Screen.Debug -> listOf(Hint("A", "Select"), BACK)
        state.top == Screen.Device -> listOf(Hint("A", "Choose"), BACK)
        else -> dataHints(state)
    }

private fun dataHints(state: AppState): List<Hint> =
    when (val data = state.data) {
        DataState.Loading -> emptyList()
        is DataState.Failed -> listOf(if (data.failure == Failure.NEWER_FORMAT) UPDATE else RETRY)
        is DataState.Ready -> screenHints(state)
    }

private fun screenHints(state: AppState): List<Hint> {
    // While the bottom screen picks, A opens the pick and B cancels it; nothing else is live.
    if (state.picking != null) return listOf(Hint("A", "Open game"), Hint("B", "Cancel"))
    val live = liveKeys(state)
    val release = Hint("A", "Release page").takeIf { state.driverFocused && releaseUrl(state) != null }
    return when (state.top) {
        is Screen.Consoles ->
            listOfNotNull(
                Hint("A", "Open").takeIf { state.results?.let { homeView(it, state.group) }?.isNotEmpty() == true },
                BACK.takeIf { state.stack.size > 1 },
                Hint("X", "Compare by game").takeIf { live.x != null },
                Hint("Y", "Change device"),
            )
        is Screen.Player ->
            listOfNotNull(
                release,
                Hint("X", "Console"),
                Hint("L1 R1", "Player").takeIf { live.shoulders != null },
                Hint("Y", "Pick a game").takeIf { live.y != null },
            )
        is Screen.Game ->
            listOfNotNull(
                release,
                backFromGame(state),
                Hint("X", "Compare players").takeIf { live.x != null },
                Hint("L1 R1", "Game").takeIf { live.shoulders != null },
            )
        is Screen.ConsoleGames -> listOf(Hint("A", "Open"), BACK)
        is Screen.Compare -> listOfNotNull(openSelected(state), BACK)
        else -> listOf(Hint("A", "Open game"), BACK)
    }
}

/** "Open Eden Duo", while a player row holds focus. */
private fun openSelected(state: AppState): Hint? =
    selectedPlayer(state)?.takeIf { state.driverFocused }?.let { Hint("A", "Open ${it.name}") }

private fun releaseUrl(state: AppState): String? {
    val catalog = state.results?.catalog
    val driver = state.focusedDriver
    return if (catalog == null || driver == null) null else catalog.driverName(driver).releaseUrl
}

/** "Back to Eden Duo" when Back returns to the player, else plain "Back". */
private fun backFromGame(state: AppState): Hint {
    val under = state.stack.getOrNull(state.stack.size - 2) as? Screen.Player
    val catalog = state.results?.catalog
    return if (under == null || catalog == null) BACK else Hint("B", "Back to ${catalog.playerOf(under.player).name}")
}
