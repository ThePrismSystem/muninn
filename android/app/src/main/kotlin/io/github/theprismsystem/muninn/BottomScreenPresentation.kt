package io.github.theprismsystem.muninn

import android.app.Presentation
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.AndroidUriHandler
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The bottom screen's window; the activity lends it its lifecycle, saved state and link opener.
 * The window's own context isn't an activity, so links opened from it would crash. Android sends
 * the controller to the screen touched last, and there to its focused window. This window takes
 * that focus, so the app behind it never gets the keys, and hands every key to the top screen's
 * window, where Muninn handles the controller.
 */
@DeviceOnly
class BottomScreenPresentation(
    private val activity: ComponentActivity,
    display: Display,
    private val content: @Composable () -> Unit,
) : Presentation(activity, display, R.style.Theme_Muninn) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(context).apply {
                // Compose saves each view's state under its id; the top screen's view has none.
                id = R.id.bottom_screen
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setViewTreeViewModelStoreOwner(activity)
                setContent {
                    CompositionLocalProvider(LocalUriHandler provides AndroidUriHandler(activity), content = content)
                }
            },
        )
    }

    // Straight to the activity's handling: with focus on this screen, the top screen's window has
    // none, and its input queue drops keys.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = activity.window.callback.dispatchKeyEvent(event)
}
