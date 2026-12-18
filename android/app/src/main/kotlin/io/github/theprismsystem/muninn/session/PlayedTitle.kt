package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.PlayerEntry
import java.text.Normalizer

/** A game a player says the owner has run: its title as the player names it, and its title ID. */
data class PlayedTitle(
    val title: String,
    val titleId: String,
)

/** "Game: <title> <title ID> (start-up check)"; the title can hold colons, so the ID is the last 16 hex digits. */
private val GAME_LINE = Regex("""^Game: (.+) ([0-9A-Fa-f]{16})\b""", RegexOption.MULTILINE)

/** One `<title>` of Cemu's cache: its ID, then its `<name>` before the title closes. */
private val CEMU_TITLE =
    Regex(
        """<title titleId="([0-9A-Fa-f]{16})"[^>]*>(?:(?!</title>).)*?<name>([^<]*)</name>""",
        RegexOption.DOT_MATCHES_ALL,
    )

/** `&amp;` goes last, so an escaped entity such as `&amp;lt;` reads as `&lt;`. */
private val XML_ENTITIES = listOf("&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&amp;" to "&")

/** The console each title-ID prefix belongs to. */
private val TITLE_CONSOLES = mapOf("0100" to "switch", "0400" to "switch-2", "0005" to "wii-u")
private const val PREFIX = 4

private val SIGNS = Regex("[™®©]")
private val MARKS = Regex("""\p{M}+""")
private val NOT_ALPHANUMERIC = Regex("[^a-z0-9]")

/** The game a Peanuts Native, Asterwake or Banana Native readiness report was written for; null without one. */
fun readinessTitle(report: String): PlayedTitle? =
    GAME_LINE.find(report)?.let { PlayedTitle(it.groupValues[1].trim(), it.groupValues[2]) }

/** Each game in Cemu's `title_list_cache.xml`. */
fun cemuTitles(xml: String): List<PlayedTitle> =
    CEMU_TITLE
        .findAll(xml)
        .map { match ->
            val name = XML_ENTITIES.fold(match.groupValues[2]) { text, (entity, char) -> text.replace(entity, char) }
            PlayedTitle(name.trim(), match.groupValues[1])
        }.toList()

/** The console a title ID names, when [player] runs it. */
fun titleConsole(
    titleId: String,
    player: PlayerEntry,
): String? = TITLE_CONSOLES[titleId.take(PREFIX)]?.takeIf { it in player.consoles }

/** A title reduced to its letters and digits: no accents, case, punctuation or trademark signs. */
fun normalizedTitle(title: String): String =
    Normalizer
        .normalize(title.replace(SIGNS, ""), Normalizer.Form.NFKD)
        .replace(MARKS, "")
        .lowercase()
        .replace(NOT_ALPHANUMERIC, "")

/**
 * Each title's catalog game, or null when none matches. A title counts only for the console its ID
 * names, and only when [player] runs it; where catalog titles tie, the first in the catalog wins.
 */
fun matchTitles(
    titles: List<PlayedTitle>,
    player: PlayerEntry,
    catalog: Catalog,
): List<String?> {
    val consoles = titles.map { titleConsole(it.titleId, player) }
    val byTitle = mutableMapOf<Pair<String, String>, String>()
    val wanted = consoles.filterNotNull().toSet()
    if (wanted.isNotEmpty()) {
        catalog.games
            .filter { it.console in wanted }
            .forEach { game ->
                // A title with no Latin letters or digits would match every other such title.
                normalizedTitle(
                    game.title,
                ).takeIf { it.isNotEmpty() }?.let { byTitle.putIfAbsent(game.console to it, game.id) }
            }
    }
    return titles.zip(consoles) { title, console -> console?.let { byTitle[it to normalizedTitle(title.title)] } }
}
