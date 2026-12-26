package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GameDriverResult
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.ResultsData
import java.time.ZoneId

private fun gameRow(
    data: ResultsData,
    entry: GameDriverResult,
    lead: Double,
    bestDriver: String?,
): GameDriverRow {
    val name = data.catalog.driverName(entry.driver)
    return GameDriverRow(
        driver = entry.driver,
        label = name.label,
        devices = entry.devices,
        delta = formatDelta(if (entry.isStock) 0.0 else lead, ROW_DIGITS),
        best = entry.driver == bestDriver,
        stock = entry.isStock,
        flagged = entry.flagged,
        maintainerTested = entry.maintainerTested,
        unverified = entry.unverified,
        minorGlitches =
            entry.minorGlitchDevices.takeIf { it > 0 }?.let { "minor glitches on ${plural(it, "device")}" },
        averageFps = formatNumber(entry.averageFps, ROW_DIGITS),
        onePercentLowFps = formatNumber(entry.onePercentLowFps, ROW_DIGITS),
        stuttersPerMinute = formatNumber(entry.stuttersPerMinute, ROW_DIGITS),
        releaseUrl = name.releaseUrl,
    )
}

private fun gameReadout(
    data: ResultsData,
    rows: List<GameDriverRow>,
    best: String,
): Readout {
    val winner = rows.find { it.best }
    val margin = percentText(data.dataset.config.recommendMargin)
    val runnerUp =
        rows
            .firstOrNull { !it.stock && !it.best }
            ?.let { RunnerUp(it.label, it.delta, if (it.flagged) "Crashes or breaks this game" else null) }
    return when {
        winner != null ->
            Readout(
                title = "Use ${winner.label}",
                delta = winner.delta,
                best = true,
                sentence = "Faster than stock in this game, backed by ${plural(winner.devices, "device")}.",
                source = sourceOf(data.catalog.driverName(winner.driver)),
                runnerUp = runnerUp,
            )
        best == STOCK ->
            Readout(
                title = "Stock is fine here",
                delta = formatDelta(0.0, ROW_DIGITS),
                best = false,
                sentence = "No driver beats stock by $margin or more in this game yet.",
                source = null,
                runnerUp = runnerUp,
            )
        else -> notRankedReadout(data)
    }
}

/** One game's drivers for one player, with their frame rates. */
fun gameView(
    data: ResultsData,
    result: PlayerResult,
    game: String,
    zone: ZoneId,
): GameView {
    val drivers =
        result.games
            .find { it.game == game }
            ?.drivers
            .orEmpty()
    val best = gameBest(data, drivers)
    val bestDriver = best.takeIf { it != STOCK && it != NONE }
    val rows = rankedOrder(drivers, bestDriver).map { (entry, lead) -> gameRow(data, entry, lead, bestDriver) }
    val catalog = data.catalog
    return GameView(
        game = game,
        title = catalog.gameTitle(result.console, game),
        breadcrumb =
            listOf(
                catalog.consoleName(result.console),
                catalog.playerOf(result.player).name,
                catalog.gpuName(result.gpuGroup),
            ).joinToString(" · "),
        meta = "Splits against stock in this game · $RENDERER · ${formatUpdated(data.dataset.generatedAt, zone)}",
        rows = rows,
        unranked = unrankedRows(data, drivers),
        readout = gameReadout(data, rows, best),
        updated = formatUpdated(data.dataset.generatedAt, zone),
    )
}
