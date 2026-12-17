package io.github.theprismsystem.muninn.app

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * Runs [action] every [periodMs] while [lifecycle] is resumed, and stops while it isn't: a
 * screen's polling must not keep reading the Thor once a game is in front of Muninn.
 */
suspend fun pollWhileResumed(
    lifecycle: Lifecycle,
    periodMs: Long,
    action: () -> Unit,
) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        while (true) {
            delay(periodMs)
            action()
        }
    }
}
