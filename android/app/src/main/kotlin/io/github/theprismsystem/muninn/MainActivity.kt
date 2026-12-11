package io.github.theprismsystem.muninn

import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.KeyGate
import io.github.theprismsystem.muninn.app.MuninnViewModel
import io.github.theprismsystem.muninn.app.SampleSources
import io.github.theprismsystem.muninn.app.SharedPrefsSettings
import io.github.theprismsystem.muninn.app.bottomDisplay
import io.github.theprismsystem.muninn.app.detectGroup
import io.github.theprismsystem.muninn.data.DATA_URL
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.UrlConnectionFetcher
import io.github.theprismsystem.muninn.ui.screens.BottomScreen
import io.github.theprismsystem.muninn.ui.screens.MuninnApp
import io.github.theprismsystem.muninn.ui.theme.MuninnTheme
import java.io.File
import java.time.Clock
import java.time.ZoneId

/** Builds the app's parts and shows the top screen full screen, as a handheld game would. */
@DeviceOnly
class MainActivity : ComponentActivity() {
    private val model: MuninnViewModel by viewModels {
        viewModelFactory {
            initializer {
                MuninnViewModel(
                    live =
                        LiveSource(
                            UrlConnectionFetcher(),
                            File(noBackupFilesDir, "results"),
                            DATA_URL,
                            Clock.systemUTC(),
                        ),
                    sample = SampleSources.of(applicationContext),
                    settings = SharedPrefsSettings(applicationContext),
                    detected = detectGroup(Build.SOC_MODEL),
                    zone = zone,
                )
            }
        }
    }

    private val zone: ZoneId = ZoneId.systemDefault()
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private var bottom: BottomScreenPresentation? = null
    private val keys = KeyGate()

    /** Shows the bottom screen on the second display, or takes it down when that display goes. */
    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = attachBottomScreen()

            override fun onDisplayRemoved(displayId: Int) = attachBottomScreen()

            override fun onDisplayChanged(displayId: Int) = Unit
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The controller's keys reach the app here, ahead of Compose, so they work whether or not
        // anything on screen has focus: Y on an empty results screen changes device, not Back.
        val activity = window.callback
        window.callback =
            object : Window.Callback by activity {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                    keys.onKey(
                        event.keyCode,
                        event.action == KeyEvent.ACTION_DOWN,
                        model.state.value,
                        model::act,
                        repeat = event.repeatCount > 0,
                    ) ||
                        activity.dispatchKeyEvent(event)
            }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MuninnTheme {
                val state by model.state.collectAsStateWithLifecycle()
                MuninnApp(state, model::act, zone)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        displays.registerDisplayListener(displayListener, null)
        attachBottomScreen()
    }

    override fun onStop() {
        displays.unregisterDisplayListener(displayListener)
        detachBottomScreen()
        super.onStop()
    }

    /** The first presentation display, else any display but the built-in one. */
    private fun secondDisplay(): Display? =
        bottomDisplay(
            presentation = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.displayId },
            all = displays.displays.map { it.displayId },
            own = display?.displayId ?: Display.DEFAULT_DISPLAY,
        )?.let(displays::getDisplay)

    private fun attachBottomScreen() {
        val display = secondDisplay()
        if (bottom?.display?.displayId == display?.displayId && bottom != null) return
        detachBottomScreen()
        bottom =
            display?.let {
                BottomScreenPresentation(this, it) {
                    MuninnTheme {
                        val state by model.state.collectAsStateWithLifecycle()
                        BottomScreen(state, model::act, zone)
                    }
                }.apply { show() }
            }
        model.act(Action.BottomScreen(bottom != null))
    }

    private fun detachBottomScreen() {
        bottom?.dismiss()
        bottom = null
        model.act(Action.BottomScreen(false))
    }
}
