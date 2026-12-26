package io.github.theprismsystem.muninn.app

import android.view.Display
import io.github.theprismsystem.muninn.capture.Blocker
import io.github.theprismsystem.muninn.capture.CAPTURE_SECONDS
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.capture.WARM_UP_SECONDS
import io.github.theprismsystem.muninn.capture.recordedMetrics
import io.github.theprismsystem.muninn.results.formatNumber
import java.util.Locale

private const val NS_PER_TENTH = 100_000_000L
private const val TENTHS_PER_SECOND = 10L
private const val SECONDS_PER_MINUTE = 60L
private const val FPS_DIGITS = 1
private const val NS_PER_SECOND = 1_000_000_000L

/** A run's clock, "0:42" or with [tenths] "0:42.3"; time before zero reads as zero. */
fun formatClock(
    ns: Long,
    tenths: Boolean,
): String {
    val allTenths = ns.coerceAtLeast(0) / NS_PER_TENTH
    val seconds = allTenths / TENTHS_PER_SECOND
    val clock = "%d:%02d".format(Locale.ROOT, seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
    return if (tenths) "$clock.${allTenths % TENTHS_PER_SECOND}" else clock
}

/** What Record says while a recorded run is armed or going and the owner is back in Muninn. */
data class WaitingCopy(
    val title: String,
    val body: String,
)

fun waitingCopy(
    run: RunPhase,
    player: String,
): WaitingCopy {
    val waiting = "Waiting for the run"
    return when (run) {
        RunPhase.Armed ->
            WaitingCopy(
                waiting,
                "Go back to $player, switch the driver if you haven't, then tap Start warm-up on the bar at the " +
                    "top of the screen.",
            )
        is RunPhase.Blocked ->
            WaitingCopy(
                waiting,
                when (run.reason) {
                    Blocker.NO_GAME ->
                        "The bar can't see $player drawing. Start the game, then tap Try again on the bar."
                    Blocker.NO_SHIZUKU -> "The bar can't reach Shizuku. Start Shizuku, then tap Try again on the bar."
                },
            )
        RunPhase.Finding, is RunPhase.WarmingUp, is RunPhase.Recording ->
            WaitingCopy(
                "Run under way",
                "The run is going in $player. Go back to the game and keep playing. While Muninn is in front, the " +
                    "game may stop drawing.",
            )
        RunPhase.Idle, is RunPhase.Finished ->
            WaitingCopy(waiting, "Open $player and Muninn puts the bar back at the top of the screen.")
    }
}

/** A recorded session whose player has left the catalog: nothing to open, and nothing the server takes. */
fun playerGoneCopy(player: String): WaitingCopy =
    WaitingCopy(
        "Muninn can't open $player",
        "$player isn't in Muninn's catalog any more, so Muninn can't open it to record a run, and the server " +
            "won't take a session for it. Discard this session and start one with another player.",
    )

/** Why a capture can't be measured, and how much of the minute it got. */
data class IncompleteCopy(
    val title: String,
    val body: String,
    val recorded: String,
)

fun incompleteCopy(
    capture: RunCapture,
    driver: String,
): IncompleteCopy {
    val recorded = formatClock(capture.frameTimesNs.lastOrNull() ?: 0, tenths = false)
    return when {
        capture.shizukuLost ->
            IncompleteCopy(
                "Shizuku stopped during the run",
                "Muninn lost Shizuku, so it has no frames for $driver. Start Shizuku again, then record the run " +
                    "again. If the game closed or froze, say it crashed.",
                recorded,
            )
        capture.settingsMoved ->
            IncompleteCopy(
                "A setting changed during the run",
                "The Thor's settings changed while $driver ran, so its numbers don't match the rest of the " +
                    "session. Set them back, then record the run again.",
                recorded,
            )
        capture.gaps > 0 ->
            IncompleteCopy(
                "Muninn missed some frames",
                "Shizuku fell behind for part of the run, so the numbers for $driver would be off. Record the run " +
                    "again, or say it crashed if the game closed or froze.",
                recorded,
            )
        else ->
            IncompleteCopy(
                "The run stopped early",
                "Muninn got $recorded of the minute from $driver. If the game closed or froze, say it crashed. If " +
                    "not, record the run again.",
                recorded,
            )
    }
}

/** A recorded run's numbers beside the glitch question. */
data class AnswerReadout(
    val average: String,
    val low: String,
    val frames: String,
)

fun answerReadout(
    frameTimesNs: List<Long>,
    targetFps: Double,
): AnswerReadout {
    val metrics = recordedMetrics(frameTimesNs, targetFps)
    val count = "%,d".format(Locale.US, frameTimesNs.size)
    return AnswerReadout(
        average = formatNumber(metrics?.averageFps, FPS_DIGITS),
        low = "1% low ${formatNumber(metrics?.onePercentLowFps, FPS_DIGITS)}",
        // The count and its noun stay on one line.
        frames = "$count frames",
    )
}

/** Which overlays a run shows: none covers Muninn while its activity is started. */
data class RunOverlays(
    val bar: Boolean,
    val panel: Boolean,
)

/**
 * [muninnDisplay] is where Muninn's activity is started, or null when it's stopped. On the top
 * screen it hides both; anywhere else its own screen or bottom panel is on the bottom screen.
 * Without [overlaysAllowed] neither shows, so the service waits for the permission rather than
 * building a window that Android refuses on every phase update.
 */
fun runOverlays(
    muninnDisplay: Int?,
    overlaysAllowed: Boolean = true,
): RunOverlays =
    RunOverlays(
        bar = overlaysAllowed && muninnDisplay != Display.DEFAULT_DISPLAY,
        panel = overlaysAllowed && muninnDisplay == null,
    )

enum class BarButton { START, STOP, RETRY }

/** The bar over the game: what it says, its clock, whether the live dot shows, and its one button. */
data class BarCopy(
    val text: String,
    val clock: String?,
    val live: Boolean,
    val button: BarButton?,
)

/** Null when the bar is hidden: no run is armed, or the capture is done. */
fun barCopy(
    phase: RunPhase,
    view: RunView,
    nowNs: Long,
): BarCopy? =
    when (phase) {
        RunPhase.Armed -> BarCopy(view.driver, null, live = false, BarButton.START)
        RunPhase.Finding -> BarCopy("Looking for ${view.player}", null, live = false, null)
        is RunPhase.WarmingUp ->
            BarCopy("Warming up", formatClock(phase.endsAtNs - nowNs, tenths = false), live = true, BarButton.STOP)
        is RunPhase.Recording ->
            BarCopy(
                "Recording ${view.driver}",
                formatClock(elapsed(phase, nowNs), tenths = false),
                live = true,
                BarButton.STOP,
            )
        is RunPhase.Blocked ->
            BarCopy(
                when (phase.reason) {
                    Blocker.NO_GAME -> "Can't see ${view.player} drawing"
                    Blocker.NO_SHIZUKU -> "Can't reach Shizuku"
                },
                null,
                live = false,
                BarButton.RETRY,
            )
        RunPhase.Idle, is RunPhase.Finished -> null
    }

/** The capture's clock, which stops at the minute. */
private fun elapsed(
    phase: RunPhase.Recording,
    nowNs: Long,
): Long = (nowNs - phase.startNs).coerceAtMost(CAPTURE_SECONDS * NS_PER_SECOND)

/** The bottom screen during the search, the warm-up and the capture. [status] is followed by the temperatures. */
data class PanelCopy(
    val header: String,
    val target: String,
    val lines: List<RunLine>,
    val clock: String,
    val caption: String,
    val status: String,
)

/** Null outside the search, the warm-up and the capture. */
fun panelCopy(
    phase: RunPhase,
    view: RunView,
    nowNs: Long,
): PanelCopy? {
    val warmingCaption = "Warming up ${view.driver}. Keep playing in the same area; recording starts at zero."
    val warming = "${view.count} · warming up"
    val state =
        when (phase) {
            RunPhase.Finding ->
                PanelState("looking for the game", WARM_UP_SECONDS * NS_PER_SECOND, warmingCaption, warming)
            is RunPhase.WarmingUp -> PanelState("warming up", phase.endsAtNs - nowNs, warmingCaption, warming)
            is RunPhase.Recording ->
                PanelState(
                    phase.averageFps?.let { "${formatNumber(it, FPS_DIGITS)} fps so far" } ?: "warming up",
                    elapsed(phase, nowNs),
                    "Recording ${view.driver}. Keep playing in the same area.",
                    "${view.count} · warm-up done",
                )
            else -> return null
        }
    return PanelCopy(
        header = "${view.game} · ${view.player}",
        target = "target ${plainNumber(view.targetFps)} fps",
        lines = view.lines.map { if (it.state == RunState.NOW) it.copy(detail = state.detail) else it },
        clock = formatClock(state.clockNs, tenths = true),
        caption = state.caption,
        status = state.status,
    )
}

private data class PanelState(
    val detail: String,
    val clockNs: Long,
    val caption: String,
    val status: String,
)
