package io.github.theprismsystem.muninn.ui.screens

/** What Record's readiness buttons open outside Muninn. */
data class CaptureTools(
    val openShizuku: () -> Unit,
    val allowShizuku: () -> Unit,
    val openOverlaySetting: () -> Unit,
    /** Shows Android's notification prompt, until it's allowed or declined twice. */
    val askForNotifications: () -> Unit,
)
