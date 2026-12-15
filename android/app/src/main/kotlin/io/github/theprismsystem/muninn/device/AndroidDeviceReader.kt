package io.github.theprismsystem.muninn.device

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.opengl.GLES20
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.app.bottomDisplay
import io.github.theprismsystem.muninn.app.canHoldPresentation

/**
 * Reads the debug report's device facts, in debug builds. It does GL and package work, so
 * run it off the main thread.
 */
@DeviceOnly
class AndroidDeviceReader(
    private val activity: Activity,
    private val facts: AndroidDeviceFacts,
) {
    fun read(): DeviceReport {
        val manager = activity.getSystemService(DisplayManager::class.java)
        val all = manager.displays.toList()
        val presentation = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.displayId }
        val own = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        return DeviceReport(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            hardware = Build.HARDWARE,
            board = Build.BOARD,
            socManufacturer = Build.SOC_MANUFACTURER,
            socModel = Build.SOC_MODEL,
            socOverride = facts.socOverride(),
            android = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            build = Build.DISPLAY,
            memBytes = facts.totalMemBytes(),
            glRenderer = GlStrings.read(GLES20.GL_RENDERER),
            glVersion = facts.glVersion(),
            batteryPercent = facts.batteryPercent(),
            batteryTempC = facts.batteryTempC(),
            displays = all.map { display(it, it.displayId in presentation) },
            ownDisplay = own,
            bottomDisplay =
                bottomDisplay(
                    presentation,
                    all.filter { canHoldPresentation(it.flags) }.map { it.displayId },
                    own,
                ),
            apps = launchable(),
        )
    }

    // getRealMetrics gives a display's rotated size and its density in one call, for any display.
    @Suppress("DEPRECATION")
    private fun display(
        display: Display,
        presentation: Boolean,
    ): DisplayReport {
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        return DisplayReport(
            display.displayId,
            display.name,
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            presentation,
        )
    }

    private fun launchable(): List<AppReport> {
        val packages = activity.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages
            .queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            .distinctBy { it.activityInfo.packageName }
            .map { entry ->
                val name = entry.activityInfo.packageName
                val info = packages.getPackageInfo(name, PackageManager.PackageInfoFlags.of(0))
                val version = info.versionName ?: info.longVersionCode.toString()
                AppReport(entry.loadLabel(packages).toString(), name, version)
            }
    }
}
