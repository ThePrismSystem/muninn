package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.RunScoreWeights
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Run
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.driverId
import io.github.theprismsystem.muninn.session.numbers

private const val DIGITS = 1

/** The lowest score a run that drew any frames keeps: MIN_RUN_SCORE in shared/src/scoring/score.ts. */
private const val MIN_RUN_SCORE = 0.001

/** A frame rate over the target, capped at 1 and, above 0, floored at MIN_RUN_SCORE. */
private fun part(
    fps: Double,
    targetFps: Double,
): Double = if (fps == 0.0) 0.0 else (fps / targetFps).coerceIn(MIN_RUN_SCORE, 1.0)

/**
 * A run's score, ported from runScore in shared/src/scoring/score.ts: the weighted harmonic
 * mean of the average and the 1% low, each as a share of the target, capped at it and, above
 * 0, floored at MIN_RUN_SCORE.
 */
fun runScore(
    averageFps: Double,
    onePercentLowFps: Double?,
    targetFps: Double,
    weights: RunScoreWeights,
): Double {
    val average = part(averageFps, targetFps)
    val low = onePercentLowFps?.let { part(it, targetFps) }
    return when {
        low == null -> average
        average == 0.0 || low == 0.0 -> 0.0
        else -> (weights.average + weights.onePercentLow) / (weights.average / average + weights.onePercentLow / low)
    }
}

data class SummaryRow(
    /** The run's place in the session, for changing its answers. */
    val index: Int,
    val label: String,
    val average: String,
    val low: String,
    val looked: String,
    /** Against the reference; null for a run that crashed or scored nothing. */
    val delta: Delta?,
)

/** The session as the done screen shows it, best first. */
data class SessionSummary(
    val rows: List<SummaryRow>,
    /** "vs stock", or "vs slowest" when stock wasn't in the session. */
    val reference: String,
    val best: String?,
    val lead: Delta?,
)

private fun looked(glitches: Glitches): String =
    when (glitches) {
        Glitches.NONE -> "Fine"
        Glitches.MINOR -> "Minor glitches"
        Glitches.MAJOR -> "Major glitches"
        Glitches.CRASHED -> "Crashed"
    }

/**
 * Each run against stock, or against the slowest run without stock, scored as the nightly
 * job scores them: when any typed run has no 1% low, every run compares on its average.
 */
fun sessionSummary(
    session: Session,
    catalog: Catalog,
    weights: RunScoreWeights,
): SessionSummary {
    val numbers = session.runs.map { it.numbers(session.info.targetFps) }
    val averageOnly = session.entry == Entry.TYPED && numbers.any { it?.onePercentLowFps == null }
    val scores =
        session.runs.zip(numbers) { run, measured ->
            measured
                ?.let {
                    runScore(
                        it.averageFps,
                        it.onePercentLowFps.takeUnless { averageOnly },
                        session.info.targetFps,
                        weights,
                    )
                }?.takeIf { it > 0 && run.glitches != Glitches.CRASHED }
        }
    val stock = session.runs.indexOfFirst { it.driver is StockDriver }.takeIf { it >= 0 && scores[it] != null }
    val reference = stock?.let { scores[it] } ?: scores.filterNotNull().minOrNull()

    fun row(
        index: Int,
        run: Run,
    ): SummaryRow {
        val delta = scores[index]?.let { score -> reference?.let { formatDelta(score / it - 1, DIGITS) } }
        return SummaryRow(
            index = index,
            label = catalog.driverName(driverId(run.driver)).label,
            average = formatNumber(numbers[index]?.averageFps, DIGITS),
            low = formatNumber(numbers[index]?.onePercentLowFps, DIGITS),
            looked = looked(run.glitches),
            delta = delta,
        )
    }
    val rows =
        session.runs
            .mapIndexed(::row)
            .sortedWith(compareByDescending<SummaryRow> { scores[it.index] ?: -1.0 })
    val best = rows.firstOrNull()?.takeIf { scores[it.index] != null }
    return SessionSummary(rows, if (stock != null) "vs stock" else "vs slowest", best?.label, best?.delta)
}
