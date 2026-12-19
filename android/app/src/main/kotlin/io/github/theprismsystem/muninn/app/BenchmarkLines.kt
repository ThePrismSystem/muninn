package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.benchmark.BenchmarkState
import io.github.theprismsystem.muninn.benchmark.VisitLine
import io.github.theprismsystem.muninn.benchmark.VisitOutcome
import io.github.theprismsystem.muninn.benchmark.VisitStage
import java.util.Locale

private const val NBSP = "\u00A0"
private const val NS_PER_MS = 1_000_000.0
private const val HZ_PER_MHZ = 1_000_000L
private const val VISITS = "Visits"

/**
 * Debug info's Scene benchmark section: the scene, then each visit of the last or current run.
 * A measured visit shows the steady pass's frame rate, 1% low and GPU time, the first pass's
 * stutters and pipelines, and the GPU clock range over both.
 */
fun benchmarkLines(
    state: BenchmarkState?,
    canDrawOverApps: Boolean,
): List<DebugLine> {
    val permission =
        DebugLine(VISITS, "Muninn needs permission to draw over other apps to start each visit", mono = false)
    val visits =
        state
            ?.lines
            .orEmpty()
            .map { visitLine(it, state?.running == true) }
            .ifEmpty { listOf(DebugLine(VISITS, "none run yet", mono = false)) }
    return listOf(DebugLine("Scene", "Sponza, CC BY 3.0", mono = false)) +
        listOfNotNull(permission.takeUnless { canDrawOverApps }) +
        visits
}

private fun visitLine(
    line: VisitLine,
    running: Boolean,
): DebugLine {
    val outcome = line.outcome
    val stage = line.stage
    return when {
        outcome is VisitOutcome.Measured -> DebugLine(line.label, measuredText(outcome))
        outcome is VisitOutcome.Failed -> DebugLine(line.label, "fails: ${outcome.reason}", mono = false)
        outcome == VisitOutcome.Interrupted ->
            DebugLine(
                line.label,
                "lost the screen, so the run stopped",
                mono = false,
            )
        stage is VisitStage.Preparing ->
            with(stage.state) {
                DebugLine(line.label, "downloading $what, ${megabytes(bytes)} of ${megabytes(totalBytes)}${NBSP}MB")
            }
        !running -> DebugLine(line.label, if (stage == null) "not run" else "stopped", mono = false)
        else -> DebugLine(line.label, stage?.let(::stageText) ?: "waiting", mono = false)
    }
}

private fun stageText(stage: VisitStage): String =
    when (stage) {
        is VisitStage.Preparing -> "downloading"
        VisitStage.Loading -> "loading"
        is VisitStage.Warming -> "${passText(stage.pass)}, warming up"
        is VisitStage.Measuring -> "${passText(stage.pass)}, measuring"
    }

private fun passText(pass: PassKind): String =
    when (pass) {
        PassKind.FIRST -> "first pass"
        PassKind.STEADY -> "steady pass"
    }

private fun measuredText(measured: VisitOutcome.Measured): String {
    val passes = listOf(measured.first, measured.steady)
    return listOfNotNull(
        measured.averageFps?.let { "${decimal(it)}${NBSP}fps" } ?: "no frames captured",
        measured.onePercentLowFps?.let { "1% low ${decimal(it)}" },
        measured.stuttersPerMinute?.let { "${decimal(it)}${NBSP}stutters a minute" },
        measured.steady.reported.gpuNsPerFrame
            ?.let { "GPU ${decimal(it / NS_PER_MS)}${NBSP}ms" },
        "${measured.first.reported.pipelinesBuilt}${NBSP}pipelines",
        clockText(
            passes.mapNotNull { it.gpu.clockMinHz }.minOrNull(),
            passes.mapNotNull { it.gpu.clockMaxHz }.maxOrNull(),
        ),
        "throttled".takeIf { passes.any { it.gpu.throttled == true } },
        "capture incomplete".takeIf { passes.any { !it.capture.complete } },
    ).joinToString(", ")
}

private fun clockText(
    minHz: Long?,
    maxHz: Long?,
): String? =
    when {
        minHz == null || maxHz == null -> null
        minHz == maxHz -> "${minHz / HZ_PER_MHZ}${NBSP}MHz"
        else -> "${minHz / HZ_PER_MHZ} to ${maxHz / HZ_PER_MHZ}${NBSP}MHz"
    }

private fun decimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)
