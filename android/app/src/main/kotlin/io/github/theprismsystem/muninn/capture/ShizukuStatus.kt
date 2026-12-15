package io.github.theprismsystem.muninn.capture

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, OUTDATED, NO_PERMISSION, READY }

/**
 * Where Shizuku stands for Muninn, from the first thing missing. [permitted] is asked last,
 * since Shizuku can only answer it once it's running and new enough.
 */
fun shizukuStatus(
    installed: Boolean,
    running: Boolean,
    preV11: Boolean,
    permitted: () -> Boolean,
): ShizukuStatus =
    when {
        !installed -> ShizukuStatus.NOT_INSTALLED
        !running -> ShizukuStatus.NOT_RUNNING
        preV11 -> ShizukuStatus.OUTDATED
        !permitted() -> ShizukuStatus.NO_PERMISSION
        else -> ShizukuStatus.READY
    }
