package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.ResultsData

/** One of the player's numbered games, with the panel's driver's lead in it when ranked. */
data class PanelGame(
    val number: Int,
    val game: String,
    val title: String,
    val delta: Delta?,
    val best: Boolean,
)

/** The driver the top screen has focused, for the bottom screen or the game picker. */
data class DriverPanel(
    /** "Switch · Eden Duo · Adreno 740", as the game screen names its player. */
    val breadcrumb: String,
    val heading: String,
    val sourceLine: String?,
    val releaseUrl: String?,
    /** One point per game; null for stock and for drivers that aren't ranked. */
    val graph: List<GraphPoint>?,
    /** Every game the player has, so the picker always has rows. */
    val games: List<PanelGame>,
    val note: String?,
)

private const val STOCK_NOTE = "The Thor's built-in driver. Every lead is measured against it."

/** "K11MCH1/AdrenoToolsDrivers · release v26.1.0", or the repository alone for a bare source id. */
private fun sourceLine(
    repository: String?,
    driver: String,
): String? {
    val release = driver.substringAfter('@', missingDelimiterValue = "")
    return repository?.let { if (release.isEmpty()) it else "$it · release $release" }
}

fun driverPanel(
    data: ResultsData,
    view: PlayerView,
    driver: String,
): DriverPanel {
    val name = data.catalog.driverName(driver)
    val series = view.graphs.find { it.driver == driver }
    val games =
        view.games.map { row ->
            val cell = row.cells.find { it.driver == driver }
            PanelGame(row.number, row.game, row.title, cell?.delta, cell?.best == true)
        }
    val note =
        when {
            driver == STOCK -> STOCK_NOTE
            series != null -> null
            else -> view.unranked.find { it.driver == driver }?.let { "Not ranked yet: ${it.caption}." }
        }
    return DriverPanel(
        breadcrumb = "${view.consoleName} · ${view.name} · ${view.gpu}",
        heading = name.label,
        sourceLine = sourceLine(name.repository, driver),
        releaseUrl = name.releaseUrl,
        graph = series?.points,
        games = games,
        note = note,
    )
}
