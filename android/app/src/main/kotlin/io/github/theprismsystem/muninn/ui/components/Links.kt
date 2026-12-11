package io.github.theprismsystem.muninn.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler

/** Opens a link in the browser; a device with no browser to take it does nothing rather than crash. */
@Composable
fun rememberOpenLink(): (String) -> Unit {
    val handler = LocalUriHandler.current
    return { url ->
        try {
            handler.openUri(url)
        } catch (_: IllegalArgumentException) {
            // No app on the device can open the link.
        }
    }
}
