package io.github.theprismsystem.muninn.capture

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, OUTDATED, NO_PERMISSION, READY }

/**
 * Where Shizuku stands for Muninn, from the first thing missing. [permitted] is asked last,
 * since Shizuku can only answer it once it's running and new enough. It gives null when Shizuku
 * stopped answering after the ping.
 */
fun shizukuStatus(
    installed: Boolean,
    running: Boolean,
    preV11: Boolean,
    permitted: () -> Boolean?,
): ShizukuStatus =
    when {
        !installed -> ShizukuStatus.NOT_INSTALLED
        !running -> ShizukuStatus.NOT_RUNNING
        preV11 -> ShizukuStatus.OUTDATED
        else ->
            when (permitted()) {
                true -> ShizukuStatus.READY
                false -> ShizukuStatus.NO_PERMISSION
                null -> ShizukuStatus.NOT_RUNNING
            }
    }
