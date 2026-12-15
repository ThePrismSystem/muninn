package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.ShizukuStatus

/** Shizuku's own site, where "Get Shizuku" goes. */
const val SHIZUKU_URL = "https://shizuku.rikka.app/"

/** The first thing Record still needs before it can capture, or [READY]. */
enum class RecordReadiness { NOT_INSTALLED, NOT_RUNNING, OUTDATED, NO_PERMISSION, NO_OVERLAY, READY }

/** Shizuku comes first: without it, the overlay permission does nothing. */
fun recordReadiness(
    shizuku: ShizukuStatus,
    overlayAllowed: Boolean,
): RecordReadiness =
    when (shizuku) {
        ShizukuStatus.NOT_INSTALLED -> RecordReadiness.NOT_INSTALLED
        ShizukuStatus.NOT_RUNNING -> RecordReadiness.NOT_RUNNING
        ShizukuStatus.OUTDATED -> RecordReadiness.OUTDATED
        ShizukuStatus.NO_PERMISSION -> RecordReadiness.NO_PERMISSION
        ShizukuStatus.READY -> if (overlayAllowed) RecordReadiness.READY else RecordReadiness.NO_OVERLAY
    }

enum class ReadinessAction { GET_SHIZUKU, OPEN_SHIZUKU, ALLOW_SHIZUKU, OPEN_OVERLAY_SETTING, START_SESSION }

/** What Record's left column says, and the button that fixes it; "Check again" sits beside it. */
data class ReadinessCopy(
    val title: String,
    val body: String,
    val action: String,
    val onAction: ReadinessAction,
    val note: String?,
    val checkAgain: Boolean,
)

private fun needs(
    title: String,
    body: String,
    action: String,
    onAction: ReadinessAction,
    note: String? = null,
) = ReadinessCopy(title, body, action, onAction, note, checkAgain = true)

fun readinessCopy(readiness: RecordReadiness): ReadinessCopy =
    when (readiness) {
        RecordReadiness.NOT_INSTALLED ->
            needs(
                "Muninn needs Shizuku",
                "Muninn reads each frame's timing through Shizuku, a free app that lets it run shell commands. " +
                    "Install Shizuku and start it, then come back here.",
                "Get Shizuku",
                ReadinessAction.GET_SHIZUKU,
            )
        RecordReadiness.NOT_RUNNING ->
            needs(
                "Shizuku isn't running",
                "Muninn reads each frame's timing through Shizuku. Start it with wireless debugging, or with root " +
                    "if your Thor is rooted, then come back here.",
                "Open Shizuku",
                ReadinessAction.OPEN_SHIZUKU,
                "Shizuku has to be started again after every reboot unless it's set to start at boot.",
            )
        RecordReadiness.OUTDATED ->
            needs(
                "Shizuku needs an update",
                "This version of Shizuku is too old for Muninn. Update it and start it, then come back here.",
                "Get Shizuku",
                ReadinessAction.GET_SHIZUKU,
            )
        RecordReadiness.NO_PERMISSION ->
            needs(
                "Allow Muninn in Shizuku",
                "Shizuku is running, but Muninn needs your permission to read frame timings through it.",
                "Allow Muninn",
                ReadinessAction.ALLOW_SHIZUKU,
            )
        RecordReadiness.NO_OVERLAY ->
            needs(
                "Let Muninn draw over games",
                "During a run, Muninn puts a small bar at the top of the game to start the warm-up and stop the " +
                    "run, and shows the timer on the bottom screen. Android asks you to allow this once, in its " +
                    "settings.",
                "Open the setting",
                ReadinessAction.OPEN_OVERLAY_SETTING,
            )
        RecordReadiness.READY ->
            ReadinessCopy(
                "Record a session",
                "Play the same spot once per driver. Muninn warms each one up for 30 seconds, then times every " +
                    "frame for a minute.",
                "Start a session",
                ReadinessAction.START_SESSION,
                note = null,
                checkAgain = false,
            )
    }
