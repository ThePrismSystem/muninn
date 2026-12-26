package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.Recommendation
import io.github.theprismsystem.muninn.data.ResultsData

/** Catalog order first, then anything the catalog doesn't know, in the order it came. */
private fun <T> catalogOrder(
    items: List<T>,
    order: List<String>,
    id: (T) -> String,
): List<T> =
    items.sortedBy { item ->
        order.indexOf(id(item)).let { if (it == -1) order.size else it }
    }

/** One console's results in a GPU group, in catalog order. */
internal fun playersOf(
    data: ResultsData,
    group: GpuGroup,
    console: String,
): List<PlayerResult> =
    catalogOrder(
        data.dataset.results.filter { it.gpuGroup == group && it.console == console },
        data.catalog.players.map { it.id },
    ) { it.player }

private fun homeLine(
    data: ResultsData,
    result: PlayerResult,
): PlayerRow {
    val player = data.catalog.playerOf(result.player)

    fun row(
        line: String,
        delta: Delta?,
        best: Boolean,
    ) = PlayerRow(result.player, player.name, player.kind, line, delta, best)
    return when (val recommendation = result.recommendation) {
        is Recommendation.UseDriver -> {
            val (summary, lead) = recommendedSummary(result, recommendation.driver)
            val tested = if (summary.maintainerTested) " · maintainer-tested" else ""
            val label = data.catalog.driverName(recommendation.driver).label
            row(
                "Use $label · ${plural(summary.devices, "device")}$tested",
                formatDelta(lead, ROW_DIGITS),
                best = true,
            )
        }
        Recommendation.Stock ->
            row(
                "Stock is fine here · ${plural(recommendedSummary(result, STOCK).summary.devices, "device")}",
                formatDelta(0.0, ROW_DIGITS),
                best = false,
            )
        Recommendation.NotRanked -> {
            val minDevices = data.dataset.config.minDevices
            val devices = customDevices(result)
            row(
                if (devices < minDevices) {
                    "Needs ${plural(minDevices, "device")} · $devices so far"
                } else {
                    "Not ranked yet · ${plural(devices, "device")}"
                },
                null,
                best = false,
            )
        }
    }
}

/** Each console with its players' best drivers, for one GPU group. */
fun homeView(
    data: ResultsData,
    group: GpuGroup,
): List<ConsoleSection> {
    val consoles =
        catalogOrder(
            data.dataset.results
                .filter { it.gpuGroup == group }
                .map { it.console }
                .distinct(),
            data.catalog.consoles.map { it.id },
        ) { it }
    return consoles.map { console ->
        val players = playersOf(data, group, console).map { homeLine(data, it) }
        ConsoleSection(
            console = console,
            name = data.catalog.consoleName(console),
            summary = players.singleOrNull()?.name ?: plural(players.size, "player"),
            players = players,
        )
    }
}
