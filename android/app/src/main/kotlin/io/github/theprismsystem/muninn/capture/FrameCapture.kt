package io.github.theprismsystem.muninn.capture

import kotlinx.coroutines.delay

/** How long one run's capture lasts, as scoring checks it (`CAPTURE_SECONDS` in scoring/src/rules.ts). */
const val CAPTURE_SECONDS = 60

private const val POLL_INTERVAL_MS = 250L

internal val LIST_LAYERS = listOf("dumpsys", "SurfaceFlinger", "--list")

internal fun latencyCommand(layer: String): List<String> = listOf("dumpsys", "SurfaceFlinger", "--latency", layer)

/** Runs a command as the shell user. Throws [ShellUnavailable] when it can't reach Shizuku or the command hangs. */
fun interface Shell {
    suspend fun run(args: List<String>): String
}

class ShellUnavailable(
    cause: Throwable? = null,
) : Exception(cause)

sealed interface Capture {
    /** Frame present times in nanoseconds from the start, and the polls that fell behind. */
    data class Frames(
        val frameTimesNs: List<Long>,
        val gaps: Int,
    ) : Capture

    data object ShizukuLost : Capture
}

/**
 * Reads a player's frame times from SurfaceFlinger through [shell]. [nanoTime] must read
 * `CLOCK_MONOTONIC`, the clock SurfaceFlinger stamps frames with.
 */
class FrameCapture(
    private val shell: Shell,
    private val nanoTime: () -> Long,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
) {
    /**
     * The layer of one of [packages] that drew most in the last second, or null when none
     * drew. Throws [ShellUnavailable] when Shizuku stops answering.
     */
    suspend fun findLayer(packages: List<String>): String? {
        val candidates = candidateLayers(shell.run(LIST_LAYERS), packages)
        if (candidates.isEmpty()) return null
        val polls = candidates.associateWith { layer -> latency(layer).let { LayerPoll(it, nanoTime()) } }
        return busiestLayer(polls)
    }

    /**
     * Polls [layer] for the [durationNs] from [startNs], calling [onPoll] with the frames kept
     * so far after each poll. The last poll comes at or after the end, so it sees the frames
     * presented just before it, or at the first poll after [stopped] turns true. A start a
     * moment past still gets the frames since then, from the layer's history. A layer that goes
     * away leaves the frames it drew.
     */
    suspend fun record(
        layer: String,
        durationNs: Long,
        startNs: Long = nanoTime(),
        stopped: () -> Boolean = { false },
        onPoll: (List<Long>) -> Unit = {},
    ): Capture {
        val recorder = FrameRecorder(startNs, durationNs)
        try {
            while (true) {
                val polledAt = nanoTime()
                recorder.add(latency(layer))
                onPoll(recorder.frameTimesNs())
                if (polledAt >= startNs + durationNs || stopped()) break
                delay(pollIntervalMs)
            }
        } catch (_: ShellUnavailable) {
            return Capture.ShizukuLost
        }
        return Capture.Frames(recorder.frameTimesNs(), recorder.gaps)
    }

    private suspend fun latency(layer: String): Latency =
        parseLatency(shell.run(latencyCommand(layer))) ?: Latency(0, emptyList(), full = false)
}
