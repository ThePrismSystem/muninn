package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.data.RunEntry
import io.github.theprismsystem.muninn.data.TopRun
import io.github.theprismsystem.muninn.data.TopRunGlitches
import io.github.theprismsystem.muninn.data.Tuning
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

/** One setting a run was made with. */
data class Fact(
    val label: String,
    val value: String,
)

/** A player's fastest run of one game. */
data class TopRunView(
    val averageFps: String,
    /** "fps with Mr. Purple Turnip T22", which follows the number. */
    val unitAndDriver: String,
    val source: Source?,
    val onePercentLowFps: String,
    val stuttersPerMinute: String,
    val minorGlitches: Boolean,
    val facts: List<Fact>,
    /** When it was recorded, or typed in and so unverified. */
    val origin: String,
)

private fun tuningFacts(tuning: Tuning): List<Fact> =
    listOfNotNull(
        tuning.profile?.let { Fact("Clocks", it) },
        Fact("CPU caps", clusterText(tuning.cpuMaxKhz)),
        tuning.gpuMaxHz?.let { Fact("GPU cap", megahertz(it)) },
    )

private fun fanText(run: TopRun): String? =
    run.fanSetting?.let { fan -> run.fanSpeedPercent?.let { "$fan · $it%" } ?: fan }

/** 60.0 as "60", and 59.94 as it is. */
private fun plain(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

fun topRunView(
    data: ResultsData,
    run: TopRun,
    zone: ZoneId,
): TopRunView {
    val driver = data.catalog.driverName(run.driver)
    val thor =
        data.catalog.thorModels
            .find { it.id == run.thorModel }
            ?.name ?: run.thorModel
    val date = formatDate(Instant.parse(run.submittedAt), zone)
    return TopRunView(
        averageFps = formatNumber(run.averageFps, ROW_DIGITS),
        unitAndDriver = "fps with ${if (run.driver == STOCK) "the stock driver" else driver.label}",
        source = sourceOf(driver),
        onePercentLowFps = formatNumber(run.onePercentLowFps, ROW_DIGITS),
        stuttersPerMinute = formatNumber(run.stuttersPerMinute, ROW_DIGITS),
        minorGlitches = run.glitches == TopRunGlitches.MINOR,
        facts =
            listOfNotNull(
                Fact("Thor", thor),
                run.performanceMode?.let { Fact("Performance mode", it) },
                fanText(run)?.let { Fact("Fan", it) },
            ) + run.tuning?.let(::tuningFacts).orEmpty() +
                listOfNotNull(
                    run.playerVersion?.let { Fact("Player version", it) },
                    Fact("Target", "${plain(run.targetFps)}${NBSP}fps"),
                ),
        origin = if (run.entry == RunEntry.RECORDED) "Recorded $date" else "Typed in $date · unverified",
    )
}
