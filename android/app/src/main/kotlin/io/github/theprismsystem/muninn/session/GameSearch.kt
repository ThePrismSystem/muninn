package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.CatalogGame
import io.github.theprismsystem.muninn.data.PlayerEntry
import io.github.theprismsystem.muninn.data.PlayerKind

private val WHITESPACE = Regex("""\s+""")

/**
 * The games a session can pick for this player. A native port runs only itself; an emulator
 * gets the console's games, matching every word of the query, titles that start with it first.
 */
fun searchGames(
    catalog: Catalog,
    console: String,
    player: PlayerEntry,
    query: String,
    limit: Int = 50,
): List<CatalogGame> {
    if (player.kind == PlayerKind.NATIVE_PORT) return catalog.games.filter { it.id == player.id }
    val whole = query.trim().lowercase()
    val words = whole.split(WHITESPACE).filter { it.isNotEmpty() }
    return catalog.games
        .asSequence()
        .filter { it.console == console && !it.nativePort }
        .map { it to it.title.lowercase() }
        .filter { (_, title) -> words.all { it in title } }
        .sortedWith(compareBy({ (_, title) -> !title.startsWith(whole) }, { (_, title) -> title }))
        .take(limit)
        .map { (game, _) -> game }
        .toList()
}
