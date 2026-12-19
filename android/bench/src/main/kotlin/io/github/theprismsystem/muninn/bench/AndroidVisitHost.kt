package io.github.theprismsystem.muninn.bench

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import kotlinx.coroutines.delay

private const val CLEAR_POLL_MS = 100L
private const val CLEAR_TRIES = 50

/**
 * CheckService's process, bound from Muninn Bench. The answer and the death both reach the
 * runner through the main thread's queue, so an answer that arrived before the process died is
 * seen first.
 */
@DeviceOnly
class AndroidVisitHost(
    private val context: Context,
) : VisitHost {
    private val main = Handler(Looper.getMainLooper())
    private var connection: ServiceConnection? = null

    override suspend fun clearLeftovers() {
        repeat(CLEAR_TRIES) {
            val left = visits()
            if (left.isEmpty()) return
            left.forEach { Process.killProcess(it) }
            delay(CLEAR_POLL_MS)
        }
    }

    override fun start(
        request: VisitRequest,
        events: (VisitEvent) -> Unit,
    ) {
        val replies =
            Messenger(
                Handler(Looper.getMainLooper()) { message ->
                    message.data.getString(KEY_JSON)?.let { events(VisitEvent.Answer(it)) }
                    true
                },
            )
        val bound =
            object : ServiceConnection {
                override fun onServiceConnected(
                    name: ComponentName,
                    binder: IBinder,
                ) {
                    binder.linkToDeath({ main.post { events(VisitEvent.Died) } }, 0)
                    val data =
                        Bundle().apply {
                            putString(KEY_TMP_DIR, request.tmpDir)
                            putString(KEY_DRIVER_DIR, request.driverDir)
                            putString(KEY_LIBRARY, request.libraryName)
                        }
                    Messenger(binder).send(
                        Message.obtain(null, MSG_RUN).apply {
                            this.data = data
                            replyTo = replies
                        },
                    )
                }

                override fun onServiceDisconnected(name: ComponentName) = events(VisitEvent.Died)
            }
        connection = bound
        context.bindService(Intent(context, CheckService::class.java), bound, Context.BIND_AUTO_CREATE)
    }

    override fun stop() {
        connection?.let { context.unbindService(it) }
        connection = null
    }

    override fun kill() = visits().forEach { Process.killProcess(it) }

    private fun visits(): List<Int> {
        val name = "${context.packageName}:visit"
        return context
            .getSystemService(ActivityManager::class.java)
            .runningAppProcesses
            .orEmpty()
            .filter { it.processName == name }
            .map { it.pid }
    }
}
