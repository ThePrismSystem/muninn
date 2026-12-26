package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GameResult
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.Recommendation
import io.github.theprismsystem.muninn.data.ResultsData
import java.text.Collator
import java.time.ZoneId
import java.util.Locale

internal fun recommendedDriver(result: PlayerResult): String? =
    (result.recommendation as? Recommendation.UseDriver)?.driver

private fun bestLabel(
    data: ResultsData,
    best: String,
    columns: List<Column>,
): String =
    when (best) {
        STOCK -> "Stock"
        NONE -> "Not ranked yet"
        else -> columns.find { it.driver == best }?.short ?: data.catalog.driverName(best).short
    }

private fun flagFor(flaggedGames: Int): String? =
    if (flaggedGames > 0) "Crashes or breaks ${plural(flaggedGames, "game")}" else null

private fun splitRows(
    data: ResultsData,
    result: PlayerResult,
): List<SplitRow> {
    val recommended = recommendedDriver(result)
    return rankedOrder(result.drivers, recommended).map { (entry, lead) ->
        val name = data.catalog.driverName(entry.driver)
        SplitRow(
            driver = entry.driver,
            label = name.label,
            devices = entry.devices,
            delta = formatDelta(if (entry.isStock) 0.0 else lead, ROW_DIGITS),
            best = entry.driver == recommended,
            stock = entry.isStock,
            maintainerTested = entry.maintainerTested,
            unverified = entry.unverified,
            flag = flagFor(entry.flaggedGames.size),
            releaseUrl = name.releaseUrl,
        )
    }
}

/** The custom splits as table columns: the source's name, or the full label when two share one. */
private fun columnsOf(
    data: ResultsData,
    splits: List<SplitRow>,
): List<Column> {
    val named = splits.filter { !it.stock }.map { it to data.catalog.driverName(it.driver).short }
    return named.map { (row, short) ->
        Column(row.driver, if (named.count { it.second == short } > 1) row.label else short, row.label)
    }
}

private fun gameRow(
    data: ResultsData,
    console: String,
    number: Int,
    entry: GameResult,
    columns: List<Column>,
): GameRow {
    val best = gameBest(data, entry.drivers)
    return GameRow(
        number = number,
        game = entry.game,
        title = data.catalog.gameTitle(console, entry.game),
        best = bestLabel(data, best, columns),
        cells =
            columns.map { column ->
                val found = entry.drivers.find { it.driver == column.driver }
                GameCell(
                    driver = column.driver,
                    delta = found?.rankedLead?.let { formatDelta(it, CELL_DIGITS) },
                    flagged = found?.flagged == true,
                    best = best == column.driver,
                )
            },
    )
}

private fun graphOf(
    column: Column,
    games: List<GameResult>,
    rows: List<GameRow>,
): GraphSeries =
    GraphSeries(
        driver = column.driver,
        label = column.label,
        short = column.short,
        points =
            games.mapIndexed { index, entry ->
                val found = entry.drivers.find { it.driver == column.driver }
                GraphPoint(
                    number = index + 1,
                    percent = found?.takeIf { it.ranked && !it.flagged }?.percent,
                    best = rows[index].cells.find { it.driver == column.driver }?.best == true,
                )
            },
    )

/** The player's games by title, the way people read them: the numbers the table, graph and picker share. */
fun titleOrder(
    data: ResultsData,
    result: PlayerResult,
): List<GameResult> {
    val collator = Collator.getInstance(Locale.ROOT)
    return result.games
        .map { it to data.catalog.gameTitle(result.console, it.game) }
        .sortedWith { a, b -> collator.compare(a.second, b.second) }
        .map { it.first }
}

/** One player's splits, game table and graphs for one GPU group and console. */
fun playerView(
    data: ResultsData,
    result: PlayerResult,
    zone: ZoneId,
): PlayerView {
    val splits = splitRows(data, result)
    val columns = columnsOf(data, splits)
    val games = titleOrder(data, result)
    val rows = games.mapIndexed { index, entry -> gameRow(data, result.console, index + 1, entry, columns) }
    val player = data.catalog.playerOf(result.player)
    val devices = result.drivers.maxOfOrNull { it.devices } ?: 0
    return PlayerView(
        console = result.console,
        consoleName = data.catalog.consoleName(result.console),
        gpu = data.catalog.gpuName(result.gpuGroup),
        groupLabel = data.catalog.groupLabel(result.gpuGroup),
        player = result.player,
        name = player.name,
        kind = player.kind,
        tabs =
            playersOf(data, result.gpuGroup, result.console).map {
                val tab = data.catalog.playerOf(it.player)
                Tab(it.player, tab.name, tab.kind, current = it.player == result.player)
            },
        meta = "Splits against stock · $RENDERER · ${plural(result.games.size, "game")} · ${plural(devices, "device")}",
        splits = splits,
        unranked = unrankedRows(data, result.drivers) { gameDevices(result, it.driver) },
        readout = playerReadout(data, result, splits),
        columns = columns,
        games = rows,
        graphs = columns.map { graphOf(it, games, rows) },
        selected = columns.find { it.driver == recommendedDriver(result) }?.driver ?: columns.firstOrNull()?.driver,
        devices = devices,
        updated = formatUpdated(data.dataset.generatedAt, zone),
    )
}
