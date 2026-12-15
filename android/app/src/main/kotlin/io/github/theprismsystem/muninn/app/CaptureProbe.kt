package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.Capture
import io.github.theprismsystem.muninn.capture.FrameCapture
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.ShizukuStatus
import io.github.theprismsystem.muninn.capture.recordedMetrics
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.device.AppReport
import java.util.Locale

private const val PROBE_SECONDS = 2
private const val NS_PER_SECOND = 1_000_000_000L

/** Only the average matters here, and stutters aren't shown, so any target will do. */
private const val PROBE_TARGET_FPS = 60.0

/** One player's layer and the frame rate it drew at over the probe. */
data class PlayerProbe(
    val name: String,
    val layer: String?,
    val averageFps: Double?,
    val gaps: Int = 0,
)

/** Whether frame capture works here: Shizuku's state, each player's probe, and whether Shizuku stopped answering. */
data class CaptureProbe(
    val status: ShizukuStatus,
    val players: List<PlayerProbe>,
    val lost: Boolean = false,
)

/**
 * Captures two seconds of each catalog player that's installed, then of [extraPackage], named
 * by its package. Runs nothing unless Shizuku is ready, and stops at the first player Shizuku
 * fails on.
 */
suspend fun probeCapture(
    status: ShizukuStatus,
    capture: FrameCapture,
    catalog: Catalog?,
    apps: List<AppReport>,
    extraPackage: String?,
): CaptureProbe {
    if (status != ShizukuStatus.READY) return CaptureProbe(status, emptyList())
    val installed = apps.map { it.packageName }.toSet()
    val targets =
        catalog?.players.orEmpty().filter { player -> player.packages.any { it in installed } }.map {
            it.name to
                it.packages
        } +
            listOfNotNull(extraPackage?.let { it to listOf(it) })
    val probed = mutableListOf<PlayerProbe>()
    for ((name, packages) in targets) {
        probed += probePlayer(name, packages, capture) ?: break
    }
    return CaptureProbe(status, probed, lost = probed.size < targets.size)
}

/** Null when Shizuku stopped answering. */
private suspend fun probePlayer(
    name: String,
    packages: List<String>,
    capture: FrameCapture,
): PlayerProbe? =
    try {
        val layer = capture.findLayer(packages)
        if (layer == null) {
            PlayerProbe(name, layer = null, averageFps = null)
        } else {
            when (val result = capture.record(layer, PROBE_SECONDS * NS_PER_SECOND)) {
                Capture.ShizukuLost -> null
                is Capture.Frames ->
                    PlayerProbe(
                        name,
                        layer,
                        recordedMetrics(result.frameTimesNs, PROBE_TARGET_FPS)?.averageFps,
                        result.gaps,
                    )
            }
        }
    } catch (_: ShellUnavailable) {
        null
    }

/** The Frame capture section of the debug report. A null [probe] is one still running. */
internal fun captureLines(probe: CaptureProbe?): List<DebugLine> {
    if (probe == null) {
        val checking = "Checking, $PROBE_SECONDS seconds for each player that's drawing"
        return listOf(DebugLine("Shizuku", checking, mono = false))
    }
    val status = DebugLine("Shizuku", statusText(probe.status), mono = false)
    val players = probe.players.map(::playerLine)
    val none =
        if (probe.status == ShizukuStatus.READY && probe.players.isEmpty() && !probe.lost) {
            listOf(DebugLine("Players", "None of the catalog's players is installed", mono = false))
        } else {
            emptyList()
        }
    val lost = if (probe.lost) listOf(DebugLine("Probe", "Shizuku stopped answering", mono = false)) else emptyList()
    return listOf(status) + players + none + lost
}

private fun statusText(status: ShizukuStatus): String =
    when (status) {
        ShizukuStatus.NOT_INSTALLED -> "Not installed"
        ShizukuStatus.NOT_RUNNING -> "Installed, not running"
        ShizukuStatus.OUTDATED -> "Too old for Muninn, update it"
        ShizukuStatus.NO_PERMISSION -> "Running, Muninn isn't allowed yet"
        ShizukuStatus.READY -> "Ready"
    }

private fun playerLine(probe: PlayerProbe): DebugLine {
    val rate = probe.averageFps?.let { String.format(Locale.ROOT, "%.1f fps over %d s", it, PROBE_SECONDS) }
    return when {
        probe.layer == null -> DebugLine(probe.name, "No layer drawing now", mono = false)
        rate == null -> DebugLine(probe.name, "${probe.layer}, too few frames to measure")
        probe.gaps > 0 -> DebugLine(probe.name, "${probe.layer}, $rate, some frames missed")
        else -> DebugLine(probe.name, "${probe.layer}, $rate")
    }
}
