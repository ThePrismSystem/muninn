package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.Blocker
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.capture.recordedMetrics
import io.github.theprismsystem.muninn.results.formatNumber
import java.util.Locale

private const val NS_PER_TENTH = 100_000_000L
private const val TENTHS_PER_SECOND = 10L
private const val SECONDS_PER_MINUTE = 60L
private const val FPS_DIGITS = 1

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
