package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.CatalogGame
import io.github.theprismsystem.muninn.session.Setup

/** The games picker's "Your games": the setup's player's matched games on the setup's console, in the order read. */
fun yourGameRows(
    played: PlayedGames?,
    setup: Setup,
    catalog: Catalog,
): List<CatalogGame> {
    val ids =
        played
            ?.takeIf { it.player == setup.player }
            ?.matches
            ?.filterNotNull()
            ?.distinct()
            .orEmpty()
    if (ids.isEmpty()) return emptyList()
    val wanted = ids.toSet()
    val byId = catalog.games.filter { it.console == setup.console && it.id in wanted }.associateBy { it.id }
    return ids.mapNotNull { byId[it] }
}

/** Debug info's Your games: the player read, then each title it listed and the catalog game it matched. */
fun gamesLines(
    played: PlayedGames?,
    catalog: Catalog?,
): List<DebugLine> {
    if (played == null) return listOf(DebugLine("Your games", "Not read", mono = false))
    val titles =
        played.titles.zip(played.matches) { title, match ->
            val game = match?.let { id -> catalog?.games?.find { it.id == id }?.title ?: id }
            DebugLine("${title.title} ${title.titleId}", game ?: "No match", mono = false)
        }
    return listOf(DebugLine("Player", played.player)) +
        titles.ifEmpty { listOf(DebugLine("Your games", "None listed", mono = false)) }
}
