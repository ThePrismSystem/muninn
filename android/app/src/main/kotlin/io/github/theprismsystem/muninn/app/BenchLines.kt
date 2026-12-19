package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.vulkanVersionText
import io.github.theprismsystem.muninn.benchmark.BenchStatus
import java.util.Locale

private const val BENCH = "Muninn Bench"
private const val NBSP = "\u00A0"
private const val BYTES_PER_MB = 1024.0 * 1024.0

/**
 * Debug info's Driver packages section: Muninn Bench, then each driver it has checked or is
 * checking. Versions and measurements are mono; words use the label face.
 */
fun benchLines(status: BenchStatus): List<DebugLine> =
    when (status) {
        BenchStatus.NotInstalled -> listOf(DebugLine(BENCH, "not installed", mono = false))
        BenchStatus.Connecting -> listOf(DebugLine(BENCH, "connecting", mono = false))
        is BenchStatus.Failed -> listOf(DebugLine(BENCH, status.reason, mono = false))
        is BenchStatus.Connected ->
            listOf(DebugLine(BENCH, "version ${status.report.benchVersion}")) +
                status.report.packages
                    .map(::packageLine)
                    .ifEmpty { listOf(DebugLine("Driver packages", "none checked yet", mono = false)) }
    }

private fun packageLine(state: PackageState): DebugLine {
    val label = state.ref?.let { "${it.source} ${it.release} ${it.name}" } ?: state.id
    val outcome = state.outcome
    return when {
        state.phase == Phase.WAITING -> DebugLine(label, "waiting", mono = false)
        state.phase == Phase.DOWNLOADING ->
            DebugLine(
                label,
                "downloading, ${megabytes(state.downloadedBytes)} of ${megabytes(state.ref?.sizeBytes ?: 0)}${NBSP}MB",
            )
        state.phase == Phase.DONE && outcome is CheckOutcome.Loads -> DebugLine(label, loadsText(outcome))
        state.phase == Phase.DONE && outcome is CheckOutcome.Fails ->
            DebugLine(
                label,
                "fails: ${outcome.reason}",
                mono = false,
            )
        else -> DebugLine(label, "checking", mono = false)
    }
}

private fun loadsText(loads: CheckOutcome.Loads): String =
    with(loads.properties) {
        "loads: $driverName, Vulkan ${vulkanVersionText(apiVersion)}, " +
            "driver ${vulkanVersionText(driverVersion)}, ${extensions.size}${NBSP}extensions"
    }

internal fun megabytes(bytes: Long): String = String.format(Locale.ROOT, "%.1f", bytes / BYTES_PER_MB)
