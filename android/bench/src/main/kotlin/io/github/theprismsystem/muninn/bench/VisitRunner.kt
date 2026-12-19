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
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

private const val ANSWER_TIMEOUT_MS = 60_000L
private const val DEATH_TIMEOUT_MS = 5_000L

/**
 * Runs each load check in a fresh :visit process: binds CheckService, sends the driver and waits
 * for the answer, the process's death, or a minute. It always waits for the process to end before
 * returning, so the next check gets a fresh one.
 */
@DeviceOnly
class VisitRunner(
    private val context: Context,
) {
    suspend fun check(
        dir: File?,
        libraryName: String?,
    ): CheckOutcome {
        val tmp =
            context.cacheDir
                .resolve("adrenotools")
                .resolve(UUID.randomUUID().toString())
                .apply { mkdirs() }
        val answer = CompletableDeferred<String?>()
        val died = CompletableDeferred<Unit>()
        val replies =
            Messenger(Handler(Looper.getMainLooper()) { message -> answer.complete(message.data.getString(KEY_JSON)) })
        val connection =
            object : ServiceConnection {
                override fun onServiceConnected(
                    name: ComponentName,
                    binder: IBinder,
                ) {
                    binder.linkToDeath({
                        died.complete(Unit)
                        answer.complete(null)
                    }, 0)
                    val data =
                        Bundle().apply {
                            putString(KEY_TMP_DIR, tmp.path)
                            putString(KEY_DRIVER_DIR, dir?.path)
                            putString(KEY_LIBRARY, libraryName)
                        }
                    Messenger(binder).send(
                        Message.obtain(null, MSG_RUN).apply {
                            this.data = data
                            replyTo = replies
                        },
                    )
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    died.complete(Unit)
                    answer.complete(null)
                }
            }
        try {
            context.bindService(Intent(context, CheckService::class.java), connection, Context.BIND_AUTO_CREATE)
            val json = withTimeoutOrNull(ANSWER_TIMEOUT_MS) { answer.await() }
            // Unbinding first keeps Android from starting the service again when the process ends.
            context.unbindService(connection)
            if (json == null && !answer.isCompleted) killVisit()
            withTimeoutOrNull(DEATH_TIMEOUT_MS) { died.await() } ?: killVisit()
            return when {
                json != null -> LoadCheck.parse(json)
                answer.isCompleted -> CheckOutcome.Fails("the driver crashed while loading")
                else -> CheckOutcome.Fails("the driver didn't answer within 60 seconds")
            }
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun killVisit() {
        val name = "${context.packageName}:visit"
        context
            .getSystemService(ActivityManager::class.java)
            .runningAppProcesses
            ?.filter { it.processName == name }
            ?.forEach { Process.killProcess(it.pid) }
    }
}
