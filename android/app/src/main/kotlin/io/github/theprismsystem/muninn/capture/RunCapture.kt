package io.github.theprismsystem.muninn.capture

import kotlinx.serialization.Serializable

/** How far either end of a capture may stray, as scoring allows (`CAPTURE_SLACK_SECONDS` in scoring/src/rules.ts). */
const val CAPTURE_SLACK_SECONDS = 1

private const val NS_PER_SECOND = 1_000_000_000L

/** One run's capture as it ended, kept with the session until the owner answers for it. */
@Serializable
data class RunCapture(
    val startTempC: Double,
    val endTempC: Double,
    /** Frame present times in whole nanoseconds from the start of the capture. */
    val frameTimesNs: List<Long>,
    /** Polls that came too late to see every frame. */
    val gaps: Int,
    /** Shizuku stopped answering, so the capture has no frames. */
    val shizukuLost: Boolean = false,
)

/**
 * Whether frame times span [durationNs] as scoring checks a capture: the first within the slack
 * of the start, the last within the slack of the end.
 */
fun coversWindow(
    frameTimesNs: List<Long>,
    durationNs: Long,
): Boolean {
    if (frameTimesNs.size < 2) return false
    val slack = CAPTURE_SLACK_SECONDS * NS_PER_SECOND
    return frameTimesNs.first() <= slack && frameTimesNs.last() in (durationNs - slack)..(durationNs + slack)
}

/** Whether frame times span the minute as scoring checks it. */
fun coversCapture(frameTimesNs: List<Long>): Boolean = coversWindow(frameTimesNs, CAPTURE_SECONDS * NS_PER_SECOND)

/** A capture Muninn can measure: Shizuku stayed, no poll fell behind, and it spans the minute. */
fun RunCapture.complete(): Boolean = !shizukuLost && gaps == 0 && coversCapture(frameTimesNs)
