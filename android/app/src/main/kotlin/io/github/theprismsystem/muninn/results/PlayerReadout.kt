package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.Recommendation
import io.github.theprismsystem.muninn.data.ResultsData

private fun wins(
    result: PlayerResult,
    driver: String,
): Int =
    result.games.count { game ->
        game.drivers
            .find { it.driver == driver }
            ?.rankedLead
            ?.let { it > 0 } == true
    }

private fun scopeOf(
    won: Int,
    games: Int,
): String =
    when {
        won != games -> "$won of ${plural(games, "game")}"
        games == 1 -> "its one game"
        else -> "all ${plural(games, "game")}"
    }

internal fun playerReadout(
    data: ResultsData,
    result: PlayerResult,
    splits: List<SplitRow>,
): Readout {
    val config = data.dataset.config
    val runnerUp =
        splits
            .firstOrNull { !it.stock && !it.best }
            ?.let { RunnerUp(it.label, it.delta, it.flag) }
    return when (val recommendation = result.recommendation) {
        Recommendation.NotRanked -> notRankedReadout(data)
        Recommendation.Stock ->
            Readout(
                title = "Stock is fine here",
                delta = formatDelta(0.0, ROW_DIGITS),
                best = false,
                sentence = "No driver beats stock by ${percentText(config.recommendMargin)} or more yet.",
                source = null,
                runnerUp = runnerUp,
            )
        is Recommendation.UseDriver -> {
            val (summary, lead) = recommendedSummary(result, recommendation.driver)
            val name = data.catalog.driverName(recommendation.driver)
            val scope = scopeOf(wins(result, recommendation.driver), summary.games)
            Readout(
                title = "Use ${name.label}",
                delta = formatDelta(lead, ROW_DIGITS),
                best = true,
                sentence = "Faster than stock in $scope, backed by ${plural(summary.devices, "device")}.",
                source = sourceOf(name),
                runnerUp = runnerUp,
            )
        }
    }
}
