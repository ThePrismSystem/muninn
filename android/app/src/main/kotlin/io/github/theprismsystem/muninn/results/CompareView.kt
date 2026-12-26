package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GameDriverResult
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.data.TopRun
import java.math.BigDecimal
import java.time.ZoneId

// The comparison of one console game's players. site/src/lib/compare.ts follows the same rules.

private val NO_RATE = BigDecimal(-1)

/** One player in a comparison, with its fastest run. */
data class ComparedPlayer(
    val player: String,
    val name: String,
    val kind: PlayerKind?,
    /** Its driver in this game and the devices behind it, or what it still needs. */
    val caption: String,
    /** Null when no driver has a frame rate. */
    val averageFps: String?,
    val onePercentLowFps: String,
    val stuttersPerMinute: String,
    val ranked: Boolean,
    /** Ahead of every other ranked player, so its frame rate takes gold. */
    val leads: Boolean,
    val flagged: Boolean,
    val topRun: TopRunView?,
)

data class CompareView(
    val console: String,
    val game: String,
    val title: String,
    val breadcrumb: String,
    /** What the numbers are and when they were built, as on the site. */
    val meta: String,
    val players: List<ComparedPlayer>,
)

data class GameChoice(
    val game: String,
    val title: String,
    val line: String,
)

/** A console's games with results, each in title order. */
data class GameChoices(
    /** Games two or more players have. */
    val shared: List<GameChoice>,
    val single: List<GameChoice>,
) {
    val isEmpty: Boolean get() = shared.isEmpty() && single.isEmpty()
}

/** A player's place in one game: its best driver there, and its frame rates as they read on screen. */
private class Standing(
    val result: PlayerResult,
    val driver: GameDriverResult?,
    val ranked: Boolean,
    val topRun: TopRun?,
) {
    val average = driver?.averageFps.rounded()
    val low = driver?.onePercentLowFps.rounded()
}

private fun Double?.rounded(): BigDecimal = if (this == null) NO_RATE else BigDecimal(formatNumber(this, ROW_DIGITS))

private val BEST_FIRST =
    compareByDescending<Standing> { it.ranked }.thenByDescending { it.average }.thenByDescending { it.low }

private fun standing(
    data: ResultsData,
    result: PlayerResult,
    game: String,
): Standing? {
    val entry = result.games.find { it.game == game } ?: return null
    val best = gameBest(data, entry.drivers)
    val ranked = entry.drivers.find { it.driver == best && it.averageFps != null }
    val fastest =
        entry.drivers
            .filter { it.averageFps != null }
            .maxWithOrNull(compareBy<GameDriverResult> { !it.flagged }.thenBy { it.averageFps })
    return Standing(result, ranked ?: fastest, ranked != null, entry.topRun)
}

/** The game's players in order: ranked ones first, then by frame rate and 1% low, then as the catalog lists them. */
private fun standings(
    data: ResultsData,
    group: GpuGroup,
    console: String,
    game: String,
): List<Standing> = playersOf(data, group, console).mapNotNull { standing(data, it, game) }.sortedWith(BEST_FIRST)

/** The first ranked player, unless the second matches it on both numbers or nobody else is ranked. */
private fun leader(standings: List<Standing>): Standing? {
    val (first, second) = standings.filter { it.ranked }.take(2).takeIf { it.size == 2 } ?: return null
    return first.takeIf { BEST_FIRST.compare(first, second) != 0 }
}

private fun caption(
    data: ResultsData,
    standing: Standing,
): String {
    val driver = standing.driver ?: return "No frame rate yet"
    return listOfNotNull(
        data.catalog.driverName(driver.driver).label,
        if (standing.ranked) plural(driver.devices, "device") else unrankedCaption(data, driver, driver.devices),
        "maintainer-tested".takeIf { driver.maintainerTested },
        "unverified".takeIf { driver.unverified },
    ).joinToString(" · ")
}

/** Every player that has the game, best first. Null when nobody has it. */
fun compareView(
    data: ResultsData,
    group: GpuGroup,
    console: String,
    game: String,
    zone: ZoneId,
): CompareView? {
    val standings = standings(data, group, console, game).ifEmpty { return null }
    val leader = leader(standings)
    return CompareView(
        console = console,
        game = game,
        title = data.catalog.gameTitle(console, game),
        breadcrumb = "${data.catalog.consoleName(console)} · ${data.catalog.gpuName(group)}",
        meta = compareMeta(data, zone),
        players =
            standings.map { standing ->
                val player = data.catalog.playerOf(standing.result.player)
                val driver = standing.driver
                ComparedPlayer(
                    player = standing.result.player,
                    name = player.name,
                    kind = player.kind,
                    caption = caption(data, standing),
                    averageFps = driver?.averageFps?.let { formatNumber(it, ROW_DIGITS) },
                    onePercentLowFps = formatNumber(driver?.onePercentLowFps, ROW_DIGITS),
                    stuttersPerMinute = formatNumber(driver?.stuttersPerMinute, ROW_DIGITS),
                    ranked = standing.ranked,
                    leads = standing === leader,
                    flagged = driver?.flagged == true,
                    topRun = standing.topRun?.let { topRunView(data, it, zone) },
                )
            },
    )
}

private fun fps(standing: Standing): String = "${formatNumber(standing.driver?.averageFps, ROW_DIGITS)}${NBSP}fps"

private fun choiceLine(
    data: ResultsData,
    standings: List<Standing>,
): String {
    fun name(standing: Standing) = data.catalog.playerOf(standing.result.player).name

    val first = standings.first()
    val leader = leader(standings)
    val rankedCount = standings.count { it.ranked }
    val who = if (standings.size == 1) name(first) else plural(standings.size, "player")
    val state =
        when {
            leader != null -> "${name(leader)} leads at ${fps(leader)}"
            rankedCount > 1 -> "tied at ${fps(first)}"
            rankedCount == 1 && standings.size > 1 -> "only ${name(first)} is ranked"
            rankedCount == 1 -> fps(first)
            standings.size == 1 && first.driver == null -> "no frame rate yet"
            else -> "not ranked yet"
        }
    return "$who · $state"
}

/** A console's games with results, and who leads each. */
fun gameChoices(
    data: ResultsData,
    group: GpuGroup,
    console: String,
): GameChoices {
    val games =
        playersOf(data, group, console)
            .flatMap { result -> result.games.map { it.game } }
            .distinct()
            .map { it to data.catalog.gameTitle(console, it) }
            .sortedWith(compareBy(TITLE_ORDER) { it.second })
            .map { (game, title) -> Triple(game, title, standings(data, group, console, game)) }
    val (shared, single) = games.partition { (_, _, standings) -> standings.size > 1 }

    fun choices(entries: List<Triple<String, String, List<Standing>>>) =
        entries.map { (game, title, standings) -> GameChoice(game, title, choiceLine(data, standings)) }
    return GameChoices(choices(shared), choices(single))
}

/** How many of the console's players have the game. */
internal fun playersWith(
    data: ResultsData,
    group: GpuGroup,
    console: String,
    game: String,
): Int = playersOf(data, group, console).count { result -> result.games.any { it.game == game } }
