package io.github.theprismsystem.muninn.bench

import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckRequest
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import io.github.theprismsystem.muninn.bench.contract.MSG_CHECK
import io.github.theprismsystem.muninn.bench.contract.MSG_CLEAR
import io.github.theprismsystem.muninn.bench.contract.MSG_PREPARE
import io.github.theprismsystem.muninn.bench.contract.MSG_PREPARING
import io.github.theprismsystem.muninn.bench.contract.MSG_REPORT
import io.github.theprismsystem.muninn.bench.contract.MSG_STATE
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.scene.SceneStore
import io.github.theprismsystem.muninn.bench.visit.ScenePreparation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The service Muninn binds. MSG_CHECK starts a check of the packages it names unless one is
 * running; MSG_STATE asks for the state. Each answer, and each change while a check runs, goes to
 * the last Messenger that asked. MSG_PREPARE gets a visit's scene and driver ready, answering its
 * own sender; MSG_CLEAR ends any visit. A running check or preparation keeps the service started,
 * so it outlives Muninn unbinding while its screen is recreated.
 */
@DeviceOnly
class BenchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { handle(it) })
    private var running: Job? = null
    private var replyTo: Messenger? = null
    private var states: List<PackageState> = emptyList()

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun handle(message: Message): Boolean {
        when (message.what) {
            MSG_PREPARE -> prepare(message)
            MSG_CLEAR -> AndroidVisitHost(this).kill()
            else -> report(message)
        }
        return true
    }

    private fun report(message: Message) {
        message.replyTo?.let { replyTo = it }
        if (message.what == MSG_CHECK && running == null) {
            request(message)?.takeIf { it.contractVersion == CONTRACT_VERSION }?.let { start(it) }
        }
        if (message.what == MSG_CHECK || message.what == MSG_STATE) send()
    }

    private fun request(message: Message): CheckRequest? =
        try {
            message.data.getString(KEY_JSON)?.let { BenchJson.decodeRequest(it) }
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun prepare(message: Message) {
        val asker = message.replyTo ?: return
        val visit =
            try {
                message.data.getString(KEY_JSON)?.let { BenchJson.decodeVisit(it) }
            } catch (_: IllegalArgumentException) {
                null
            }
        when {
            running != null -> answer(asker, PrepareState.Failed("Muninn Bench is busy"))
            visit == null -> answer(asker, PrepareState.Failed("Muninn Bench couldn't read the visit"))
            else -> startPreparing(visit, asker)
        }
    }

    private fun startPreparing(
        visit: SceneVisit,
        asker: Messenger,
    ) {
        startService(Intent(this, BenchService::class.java))
        val host = AndroidVisitHost(this)
        val preparation =
            ScenePreparation(
                SceneStore(noBackupFilesDir.resolve("scene"))::prepare,
                PackageStore(noBackupFilesDir.resolve("drivers")),
                host::clearLeftovers,
            )
        running =
            scope.launch {
                try {
                    val end = preparation.prepare(visit) { state -> main.post { answer(asker, state) } }
                    main.post { answer(asker, end) }
                } finally {
                    main.post {
                        running = null
                        stopSelf()
                    }
                }
            }
    }

    private fun answer(
        asker: Messenger,
        state: PrepareState,
    ) {
        val message =
            Message.obtain(null, MSG_PREPARING).apply {
                data = Bundle().apply { putString(KEY_JSON, BenchJson.encode(state)) }
            }
        try {
            asker.send(message)
        } catch (_: RemoteException) {
            // Muninn has gone; the preparation finishes for the next visit.
        }
    }

    private fun start(request: CheckRequest) {
        startService(Intent(this, BenchService::class.java))
        val queue =
            CheckQueue(
                PackageStore(noBackupFilesDir.resolve("drivers")),
                "arm64-v8a" in Build.SUPPORTED_ABIS,
                VisitRunner(AndroidVisitHost(this), cacheDir.resolve("adrenotools"))::check,
            ) { latest ->
                main.post {
                    states = latest
                    send()
                }
            }
        running =
            scope.launch {
                try {
                    queue.run(request.packages)
                } finally {
                    main.post {
                        running = null
                        send()
                        stopSelf()
                    }
                }
            }
    }

    private fun send() {
        val report = BenchReport(CONTRACT_VERSION, BuildConfig.VERSION_NAME, running != null, states)
        val message =
            Message.obtain(null, MSG_REPORT).apply {
                data =
                    Bundle().apply { putString(KEY_JSON, BenchJson.encode(report)) }
            }
        try {
            replyTo?.send(message)
        } catch (_: RemoteException) {
            replyTo = null
        }
    }
}
