package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.PlayerEntry
import io.github.theprismsystem.muninn.device.GameLibrary
import io.github.theprismsystem.muninn.session.PlayedTitle
import io.github.theprismsystem.muninn.session.matchTitles
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The games [player]'s own list says the owner has run, and each one's catalog game or null. */
data class PlayedGames(
    val player: String,
    val titles: List<PlayedTitle>,
    val matches: List<String?>,
)

/**
 * Reads the setup's player's game list for the game picker, never while a session is open. Picking
 * a player reads it once, and again while nothing came back (Shizuku may start later); [refresh]
 * with `again` reads it anew, as when the owner returns from playing. An answer for a player no
 * longer picked is dropped.
 */
internal class GameShelf(
    private val library: GameLibrary,
    private val io: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SessionState>,
) {
    private var reading: String? = null

    /** The catalog and the setup's player, when that player's games need reading. */
    private fun wanted(
        now: SessionState,
        again: Boolean,
    ): Pair<Catalog, PlayerEntry>? {
        val picked =
            now.data?.catalog?.let { catalog ->
                catalog.players.find { it.id == now.setup.player }?.let { catalog to it }
            }
        val id = picked?.second?.id
        val read = !again && now.played?.let { it.player == id && it.titles.isNotEmpty() } == true
        return picked?.takeUnless { now.session != null || read || reading == id }
    }

    fun refresh(again: Boolean = false) {
        val (catalog, player) = wanted(state.value, again) ?: return
        reading = player.id
        scope.launch {
            val titles = library.titles(player)
            val matches = withContext(io) { matchTitles(titles, player, catalog) }
            if (reading == player.id) reading = null
            state.update {
                if (it.setup.player ==
                    player.id
                ) {
                    it.copy(played = PlayedGames(player.id, titles, matches))
                } else {
                    it
                }
            }
        }
    }
}
