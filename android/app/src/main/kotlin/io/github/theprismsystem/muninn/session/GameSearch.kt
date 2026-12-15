package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.CatalogGame

private val WHITESPACE = Regex("""\s+""")

/**
 * The console's games a session can pick, for any player on it, matching every word of the
 * query, titles that start with it first.
 */
fun searchGames(
    catalog: Catalog,
    console: String,
    query: String,
    limit: Int = 50,
): List<CatalogGame> {
    val whole = query.trim().lowercase()
    val words = whole.split(WHITESPACE).filter { it.isNotEmpty() }
    return catalog.games
        .asSequence()
        .filter { it.console == console }
        .map { it to it.title.lowercase() }
        .filter { (_, title) -> words.all { it in title } }
        .sortedWith(compareBy({ (_, title) -> !title.startsWith(whole) }, { (_, title) -> title }))
        .take(limit)
        .map { (game, _) -> game }
        .toList()
}
