package io.github.theprismsystem.muninn.benchmark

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
import android.os.RemoteException
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.bench.contract.BENCH_SERVICE
import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckRequest
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import io.github.theprismsystem.muninn.bench.contract.MSG_CHECK
import io.github.theprismsystem.muninn.bench.contract.MSG_REPORT
import io.github.theprismsystem.muninn.bench.contract.MSG_STATE
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Muninn's binding to Muninn Bench. It asks for the state on each connect and passes every report
 * through statusOf. A check keeps running in Muninn Bench while the binding drops and comes back.
 * Calls and callbacks all run on the main thread.
 */
@DeviceOnly
class BenchConnection(
    private val context: Context,
    private val benchPackage: String,
) {
    private val current = MutableStateFlow<BenchStatus>(BenchStatus.Connecting)
    val status: StateFlow<BenchStatus> = current.asStateFlow()

    private var service: Messenger? = null
    private var bound = false

    /** A check asked for before the binding came up, sent once it does. */
    private var pending: Message? = null

    private val replies =
        Messenger(
            Handler(Looper.getMainLooper()) { message ->
                if (message.what == MSG_REPORT) message.data.getString(KEY_JSON)?.let { current.value = statusOf(it) }
                true
            },
        )

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName,
                binder: IBinder,
            ) {
                service = Messenger(binder)
                send(pending ?: Message.obtain(null, MSG_STATE))
                pending = null
            }

            // Android binds again by itself when Muninn Bench's process comes back.
            override fun onServiceDisconnected(name: ComponentName) {
                service = null
                current.value = BenchStatus.Connecting
            }

            // Muninn Bench was updated or removed: this binding is over, so make a new one.
            override fun onBindingDied(name: ComponentName) {
                close()
                bind()
            }
        }

    init {
        bind()
    }

    fun check(packages: List<PackageRef>) {
        val request =
            Message.obtain(null, MSG_CHECK).apply {
                data =
                    Bundle().apply { putString(KEY_JSON, BenchJson.encode(CheckRequest(CONTRACT_VERSION, packages))) }
            }
        if (service != null) {
            send(request)
        } else {
            pending = request
            // Muninn Bench may have been installed since the last try.
            if (!bound) bind()
        }
    }

    fun close() {
        if (bound) context.unbindService(connection)
        bound = false
        service = null
    }

    private fun bind() {
        current.value = BenchStatus.Connecting
        val intent = Intent().setClassName(benchPackage, BENCH_SERVICE)
        bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        if (!bound) {
            // Android keeps the connection registered even when it finds nothing to bind.
            context.unbindService(connection)
            current.value = BenchStatus.NotInstalled
        }
    }

    private fun send(message: Message) {
        message.replyTo = replies
        try {
            service?.send(message)
        } catch (_: RemoteException) {
            // onServiceDisconnected follows.
        }
    }
}
