package io.github.theprismsystem.muninn.bench

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON

const val MSG_RUN = 1
const val KEY_DRIVER_DIR = "driverDir"
const val KEY_LIBRARY = "libraryName"
const val KEY_TMP_DIR = "tmpDir"

/**
 * Runs one load check in the :visit process, answers with its JSON, then ends the process, so
 * each driver loads into a process of its own and a driver that crashes takes only that one.
 */
@DeviceOnly
class CheckService : Service() {
    private val messenger =
        Messenger(
            Handler(Looper.getMainLooper()) { message ->
                if (message.what == MSG_RUN) run(message.data, message.replyTo)
                true
            },
        )

    override fun onBind(intent: Intent): IBinder = messenger.binder

    private fun run(
        data: Bundle,
        replyTo: Messenger,
    ) {
        Thread {
            val json =
                NativeLoadCheck.run(
                    applicationInfo.nativeLibraryDir,
                    data.getString(KEY_TMP_DIR).orEmpty(),
                    data.getString(KEY_DRIVER_DIR),
                    data.getString(KEY_LIBRARY),
                )
            replyTo.send(Message.obtain().apply { this.data = Bundle().apply { putString(KEY_JSON, json) } })
            Process.killProcess(Process.myPid())
        }.start()
    }
}
