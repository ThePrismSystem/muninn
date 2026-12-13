package io.github.theprismsystem.muninn.device

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import io.github.theprismsystem.muninn.DeviceOnly

private const val TENTHS = 10.0
private const val PERCENT = 100

/**
 * The real device. Debug builds can be told the chip through the `debug.muninn.soc` system
 * property (`adb shell setprop debug.muninn.soc SM8550`), so an emulator can run a session
 * against staging; release builds pass [readDebugSoc] false and never read it.
 */
@DeviceOnly
class AndroidDeviceFacts(
    private val context: Context,
    private val readDebugSoc: Boolean,
) : DeviceFacts {
    // The API needs the ID to tell one Thor from another, and keeps only its keyed hash.
    @SuppressLint("HardwareIds")
    override fun androidId(): String = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)

    private fun debugSoc(): String? =
        runCatching {
            ProcessBuilder("/system/bin/getprop", "debug.muninn.soc")
                .start()
                .inputStream
                .bufferedReader()
                .use { it.readText().trim() }
        }.getOrNull()?.ifEmpty { null }

    override fun socModel(): String = (if (readDebugSoc) debugSoc() else null) ?: Build.SOC_MODEL

    override fun totalMemBytes(): Long {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return memory.totalMem
    }

    override fun androidBuild(): String = Build.DISPLAY

    private fun battery(): Intent? =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)

    override fun batteryTempC(): Double = (battery()?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / TENTHS

    override fun batteryPercent(): Int {
        val intent = battery()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, PERCENT) ?: PERCENT
        return level * PERCENT / scale.coerceAtLeast(1)
    }

    override fun installedVersion(packages: List<String>): String? =
        packages.firstNotNullOfOrNull { name ->
            try {
                val info = context.packageManager.getPackageInfo(name, PackageManager.PackageInfoFlags.of(0))
                info.versionName ?: info.longVersionCode.toString()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }

    /** GL_VERSION from a 1 x 1 offscreen context, made and torn down here. */
    override fun glVersion(): String {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val attributes =
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE,
                EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE,
                EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0)
        val config = configs[0]
        val size = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        val surface = EGL14.eglCreatePbufferSurface(display, config, size, 0)
        val version = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        val gl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, version, 0)
        return try {
            EGL14.eglMakeCurrent(display, surface, surface, gl)
            GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(display, gl)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglTerminate(display)
        }
    }
}
