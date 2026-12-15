package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.capture.recordedMetrics

/** What a run measured: typed in, or worked out from its frame times. */
data class RunNumbers(
    val averageFps: Double,
    val onePercentLowFps: Double?,
)

/** A run's numbers; null for a recorded run with fewer than two distinct frame times. */
fun Run.numbers(targetFps: Double): RunNumbers? =
    when (this) {
        is TypedRun -> RunNumbers(averageFps, onePercentLowFps)
        is RecordedRun ->
            recordedMetrics(
                frameTimesNs,
                targetFps,
            )?.let { RunNumbers(it.averageFps, it.onePercentLowFps) }
    }
