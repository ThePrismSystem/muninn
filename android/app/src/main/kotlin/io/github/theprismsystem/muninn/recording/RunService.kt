package io.github.theprismsystem.muninn.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.theprismsystem.muninn.BuildConfig
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.BarButton
import io.github.theprismsystem.muninn.app.SharedPrefsSettings
import io.github.theprismsystem.muninn.app.barCopy
import io.github.theprismsystem.muninn.app.bottomDisplay
import io.github.theprismsystem.muninn.app.canHoldPresentation
import io.github.theprismsystem.muninn.app.panelCopy
import io.github.theprismsystem.muninn.app.runOverlays
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.device.AndroidDeviceFacts
import io.github.theprismsystem.muninn.ui.run.RunBar
import io.github.theprismsystem.muninn.ui.run.RunPanel
import io.github.theprismsystem.muninn.ui.run.barDrag
import io.github.theprismsystem.muninn.ui.run.rememberNowNs
import io.github.theprismsystem.muninn.ui.theme.MuninnTheme
import io.github.theprismsystem.muninn.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val NOTIFICATION_ID = 1
private const val CHANNEL = "runs"
private const val TEMPERATURE_POLL_MS = 5_000L
private const val PASS_THROUGH_ALPHA = 0.8f

/**
 * Keeps a recorded run going while the game is in front, and shows its bar over the game on the
 * top screen and its live panel on the bottom screen, as [runOverlays] allows. Stops once the
 * run is disarmed.
 */
@DeviceOnly
class RunService :
    LifecycleService(),
    SavedStateRegistryOwner {
    /** A window this service added, and the window manager of the display that holds it. */
    private class Overlay(
        val windows: WindowManager,
        val view: View,
    )

    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val parts by lazy { Recorders.get(this) }
    private val tempC = MutableStateFlow<Double?>(null)
    private var bar: Overlay? = null
    private var panel: Overlay? = null

    override fun onCreate() {
        savedState.performAttach()
        savedState.performRestore(null)
        super.onCreate()
        // In the foreground before anything can stop the service.
        goForeground()
        val facts = AndroidDeviceFacts(this, readDebugSoc = BuildConfig.DEBUG)
        lifecycleScope.launch {
            while (true) {
                tempC.value = withContext(Dispatchers.IO) { facts.batteryTempC() }
                delay(TEMPERATURE_POLL_MS)
            }
        }
        lifecycleScope.launch {
            combine(parts.recorder.phase, Recorders.view, Recorders.muninnDisplay.current, ::Triple)
                .collect { (phase, view, muninn) ->
                    if (phase == RunPhase.Idle || view == null) {
                        stopSelf()
                    } else {
                        val overlays = runOverlays(muninn, Settings.canDrawOverlays(this@RunService))
                        showBar(overlays.bar && barCopy(phase, view, 0) != null)
                        showPanel(overlays.panel && panelCopy(phase, view, 0) != null)
                    }
                }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        super.onStartCommand(intent, flags, startId)
        // Each arm starts the service again; the notification follows the driver.
        goForeground()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        bar = removed(bar)
        panel = removed(panel)
        super.onDestroy()
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.runs_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val view = Recorders.view.value
        val open =
            PendingIntent.getActivity(this, 0, Recorders.backToMuninn(this), PendingIntent.FLAG_IMMUTABLE)
        val notification =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_run)
                .setContentTitle(view?.let { getString(R.string.run_notification, it.driver, it.player) })
                .setContentIntent(open)
                .setOngoing(true)
                .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showBar(show: Boolean) {
        bar =
            when {
                show && bar == null -> {
                    val params =
                        overlayParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        )
                    params.gravity = Gravity.TOP or Gravity.START
                    // Clear of the screen's corner by the same margin on both sides, until the owner moves it.
                    val inset = (Space.md.value * resources.displayMetrics.density).roundToInt()
                    val window = BarWindow(params, SharedPrefsSettings(this), Recorders.view.value?.playerId, inset)
                    added(Display.DEFAULT_DISPLAY, params) {
                        val phase by parts.recorder.phase.collectAsState()
                        val view by Recorders.view.collectAsState()
                        val copy = view?.let { barCopy(phase, it, rememberNowNs()) }
                        copy?.let {
                            RunBar(
                                it,
                                onButton = { button ->
                                    if (button == BarButton.STOP) parts.recorder.stop() else parts.recorder.start()
                                },
                                modifier =
                                    Modifier
                                        .onSizeChanged(window::resized)
                                        .barDrag(window::down, window::move, window::end),
                            )
                        }
                    }?.also { window.attach(it.windows, it.view) }
                }
                !show -> removed(bar)
                else -> bar
            }
    }

    private fun showPanel(show: Boolean) {
        val bottom = if (show && panel == null) bottomScreen() else null
        panel =
            when {
                bottom != null -> {
                    val params =
                        overlayParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                        )
                    // Android lets touches through another app's overlay only at this opacity or
                    // less, and caps it here anyway; the game under the panel stays touchable.
                    params.alpha = PASS_THROUGH_ALPHA
                    added(bottom, params) {
                        val phase by parts.recorder.phase.collectAsState()
                        val view by Recorders.view.collectAsState()
                        val temperature by tempC.collectAsState()
                        val shown = view
                        val copy = shown?.let { panelCopy(phase, it, rememberNowNs()) }
                        if (shown != null && copy != null) RunPanel(copy, temperature, shown.sessionStartTempC)
                    }
                }
                !show -> removed(panel)
                else -> panel
            }
    }

    /** The bottom screen, as Muninn's own bottom panel finds it. */
    private fun bottomScreen(): Int? {
        val displays = getSystemService(DisplayManager::class.java)
        return bottomDisplay(
            presentation = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.displayId },
            all = displays.displays.filter { canHoldPresentation(it.flags) }.map { it.displayId },
            own = Display.DEFAULT_DISPLAY,
        )
    }

    /**
     * An overlay window that never takes focus, so the game keeps the controller. It's laid out
     * from the display's edges, past any system bar: the bar stays put when a game shows or hides
     * the status bar, and the panel covers the whole bottom screen.
     */
    private fun overlayParams(
        size: Int,
        flags: Int,
    ): WindowManager.LayoutParams =
        WindowManager
            .LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }

    /** [content] in a new window on [displayId], or null when the display is gone or overlays aren't allowed. */
    private fun added(
        displayId: Int,
        params: WindowManager.LayoutParams,
        content: @Composable () -> Unit,
    ): Overlay? {
        val display = getSystemService(DisplayManager::class.java).getDisplay(displayId) ?: return null
        val context = createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val view =
            ComposeView(context).apply {
                setViewTreeLifecycleOwner(this@RunService)
                setViewTreeSavedStateRegistryOwner(this@RunService)
                setContent { MuninnTheme(content) }
            }
        val windows = context.getSystemService(WindowManager::class.java)
        return try {
            windows.addView(view, params)
            Overlay(windows, view)
        } catch (_: WindowManager.BadTokenException) {
            null
        } catch (_: WindowManager.InvalidDisplayException) {
            null
        }
    }

    private fun removed(overlay: Overlay?): Overlay? {
        overlay?.let { it.windows.removeViewImmediate(it.view) }
        return null
    }
}
