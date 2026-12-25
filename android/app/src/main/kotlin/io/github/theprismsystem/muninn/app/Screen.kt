package io.github.theprismsystem.muninn.app

import kotlinx.serialization.Serializable

/** A screen on the back stack. The app navigates by ids, so each carries only what it shows. */
@Serializable
sealed interface Screen {
    /** The consoles list, with [console] focused; null focuses the first. */
    @Serializable
    data class Consoles(
        val console: String?,
    ) : Screen

    @Serializable
    data class Player(
        val console: String,
        val player: String,
    ) : Screen

    @Serializable
    data class Game(
        val console: String,
        val player: String,
        val game: String,
    ) : Screen

    /** A console's games with results, to compare the players of one; [game] takes focus. */
    @Serializable
    data class ConsoleGames(
        val console: String,
        val game: String?,
    ) : Screen

    /** Every player that has one game, with [player]'s fastest run; null shows the first player's. */
    @Serializable
    data class Compare(
        val console: String,
        val game: String,
        val player: String?,
    ) : Screen

    /** Which Thor this is, which picks the GPU group. */
    @Serializable
    data object Device : Screen

    @Serializable
    data object Data : Screen

    /** Debug builds only: what the app reads from the device and the catalog, to copy or share. */
    @Serializable
    data object Debug : Screen

    /** Typed sessions: starting one, running it, and the sessions sent. */
    @Serializable
    data object Record : Screen

    /** False for the screens that work whether or not the results have this screen's entry. */
    val readsResults: Boolean
        get() = this != Device && this != Data && this != Debug && this != Record

    /** The driver panel and its game list on the top screen, for a device with no second display. */
    @Serializable
    data class Games(
        val console: String,
        val player: String,
        val driver: String,
    ) : Screen
}

/** The console and player a screen belongs to, if it belongs to one. */
internal val Screen.playerKey: Pair<String, String>?
    get() =
        when (this) {
            is Screen.Player -> console to player
            is Screen.Game -> console to player
            is Screen.Games -> console to player
            else -> null
        }
