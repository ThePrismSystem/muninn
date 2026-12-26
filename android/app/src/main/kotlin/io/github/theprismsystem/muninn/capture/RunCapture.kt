package io.github.theprismsystem.muninn.capture

import kotlinx.serialization.Serializable

/** How far either end of a capture may stray, as scoring allows (`CAPTURE_SLACK_SECONDS` in scoring/src/rules.ts). */
const val CAPTURE_SLACK_SECONDS = 1

/** The panel's top refresh rate and how far over it jitter may take an average, as in scoring/src/rules.ts. */
private const val MAX_FPS = 120.0
private const val RECORDED_FPS_TOLERANCE = 1.01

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
    /** A setting the session's Start read differed as the capture started or ended. */
    val settingsMoved: Boolean = false,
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

/**
 * Whether scoring takes these frame times for a run that didn't crash: they only go forward,
 * span the minute, and average no more than the panel can show. shared/fixtures/recorded-captures.json
 * holds the cases both sides check.
 */
fun meetsCaptureRules(frameTimesNs: List<Long>): Boolean {
    if (!coversCapture(frameTimesNs) || frameTimesNs.zipWithNext().any { (a, b) -> b <= a }) return false
    val fps = (frameTimesNs.size - 1) * NS_PER_SECOND.toDouble() / (frameTimesNs.last() - frameTimesNs.first())
    return fps <= MAX_FPS * RECORDED_FPS_TOLERANCE
}

/**
 * A capture Muninn can measure and send: Shizuku stayed, the settings held, no poll fell behind,
 * and scoring takes its frames.
 */
fun RunCapture.complete(): Boolean = !shizukuLost && !settingsMoved && gaps == 0 && meetsCaptureRules(frameTimesNs)
