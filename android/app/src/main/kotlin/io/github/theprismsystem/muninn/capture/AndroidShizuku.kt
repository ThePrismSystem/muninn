package io.github.theprismsystem.muninn.capture

import android.content.Context
import android.content.pm.PackageManager
import io.github.theprismsystem.muninn.DeviceOnly
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val BINDER_WAIT_MS = 1_000L
private const val PERMISSION_REQUEST = 0

/** Reads Shizuku's state on the device. [status] may block for a second, so call it off the main thread. */
@DeviceOnly
class AndroidShizuku(
    private val context: Context,
) {
    fun status(): ShizukuStatus =
        shizukuStatus(
            installed = installed(),
            running = binderArrived(),
            preV11 = Shizuku.isPreV11(),
            permitted = { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED },
        )

    fun requestPermission() {
        Shizuku.requestPermission(PERMISSION_REQUEST)
    }

    private fun installed(): Boolean =
        try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    /** Shizuku hands its binder over just after the app starts, so wait a moment for it. */
    private fun binderArrived(): Boolean {
        val arrived = CountDownLatch(1)
        val listener = Shizuku.OnBinderReceivedListener { arrived.countDown() }
        Shizuku.addBinderReceivedListenerSticky(listener)
        arrived.await(BINDER_WAIT_MS, TimeUnit.MILLISECONDS)
        Shizuku.removeBinderReceivedListener(listener)
        return Shizuku.pingBinder()
    }
}
