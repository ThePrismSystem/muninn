package io.github.theprismsystem.muninn.recording

import android.content.Context
import android.content.Intent
import io.github.theprismsystem.muninn.BuildConfig
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.MainActivity
import io.github.theprismsystem.muninn.app.MuninnDisplay
import io.github.theprismsystem.muninn.app.RunView
import io.github.theprismsystem.muninn.app.SharedPrefsSettings
import io.github.theprismsystem.muninn.capture.FrameCapture
import io.github.theprismsystem.muninn.capture.RunRecorder
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShizukuShell
import io.github.theprismsystem.muninn.device.AndroidClusterTune
import io.github.theprismsystem.muninn.device.AndroidDeviceFacts
import io.github.theprismsystem.muninn.device.AndroidSystemSettings
import io.github.theprismsystem.muninn.device.DeviceSettingsReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** The process's one recorder, so a run outlives the activity that armed it. */
@DeviceOnly
object Recorders {
    /**
     * The recorder and the frame capture it reads through, which Debug info's probe shares, and
     * the Shizuku shell under both, which also reads the Thor's settings.
     */
    class Parts(
        val recorder: RunRecorder,
        val capture: FrameCapture,
        val shell: Shell,
    )

    @Volatile private var parts: Parts? = null

    /** What the bar and the live panel show for the run armed now. */
    val view = MutableStateFlow<RunView?>(null)

    val muninnDisplay = MuninnDisplay()

    /** Muninn's activity brought to the front, the one already running if there is one. */
    fun backToMuninn(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    fun get(context: Context): Parts = parts ?: synchronized(this) { parts ?: build(context.applicationContext) }

    private fun build(app: Context): Parts {
        // System.nanoTime reads CLOCK_MONOTONIC, the clock SurfaceFlinger stamps frames with.
        val shell = ShizukuShell(app)
        val capture = FrameCapture(shell, System::nanoTime)
        val facts = AndroidDeviceFacts(app, readDebugSoc = BuildConfig.DEBUG)
        val thor =
            DeviceSettingsReader(
                facts,
                AndroidSystemSettings(app),
                shell,
                AndroidClusterTune(app),
                SharedPrefsSettings(app),
            )
        val recorder =
            RunRecorder(
                capture,
                System::nanoTime,
                { withContext(Dispatchers.IO) { facts.batteryTempC() } },
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                { thor.read(askClusterTune = false).settings },
            ) {
                // Back to Muninn for the answer. Drawing over other apps lets it start an
                // activity from the background.
                app.startActivity(backToMuninn(app))
            }
        return Parts(recorder, capture, shell).also { parts = it }
    }
}
