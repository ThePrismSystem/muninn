package io.github.theprismsystem.muninn.recording

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.Display
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.app.RecordReadiness
import io.github.theprismsystem.muninn.app.RunControl
import io.github.theprismsystem.muninn.app.RunView
import io.github.theprismsystem.muninn.app.recordReadiness
import io.github.theprismsystem.muninn.capture.AndroidShizuku
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.capture.RunRequest
import kotlinx.coroutines.flow.StateFlow

/**
 * Runs through the process's recorder and opens the player on the top screen. In debug builds
 * [playerOverride] (`adb shell setprop debug.muninn.player <package>`) stands in for the
 * player's packages, so any app that draws can be recorded.
 */
@DeviceOnly
class AndroidRunControl(
    private val context: Context,
    private val playerOverride: String?,
) : RunControl {
    private val parts = Recorders.get(context)
    private val shizuku = AndroidShizuku(context)

    override val phase: StateFlow<RunPhase> = parts.recorder.phase

    override fun readiness(): RecordReadiness = recordReadiness(shizuku.status(), Settings.canDrawOverlays(context))

    override fun arm(
        request: RunRequest,
        view: RunView,
    ) {
        val packages = playerOverride?.let(::listOf) ?: request.packages
        Recorders.view.value = view
        parts.recorder.arm(request.copy(packages = packages))
        context.startForegroundService(Intent(context, RunService::class.java))
        val open = packages.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) } ?: return
        val top = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), top.toBundle())
    }

    override fun disarm() {
        parts.recorder.disarm()
        Recorders.view.value = null
    }
}
