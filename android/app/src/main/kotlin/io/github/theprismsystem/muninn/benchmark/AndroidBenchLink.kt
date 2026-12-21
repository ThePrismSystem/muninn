package io.github.theprismsystem.muninn.benchmark

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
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
import android.view.Display
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.bench.contract.BENCH_SERVICE
import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.KEY_JSON
import io.github.theprismsystem.muninn.bench.contract.KEY_MESSENGER
import io.github.theprismsystem.muninn.bench.contract.MSG_CLEAR
import io.github.theprismsystem.muninn.bench.contract.MSG_PREPARE
import io.github.theprismsystem.muninn.bench.contract.MSG_PREPARING
import io.github.theprismsystem.muninn.bench.contract.MSG_SCENE_EVENT
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.VISIT_ACTIVITY
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val STATE_TIMEOUT_MS = 60_000L
private const val STOPPED_ANSWERING = "Muninn Bench stopped answering"
private const val STOPPED = "Muninn Bench stopped"
private const val NOT_STARTED = "Muninn Bench's visit didn't start"

/**
 * Muninn's side of a benchmark's visits. It binds Muninn Bench's service for as long as the run
 * lasts, apart from Debug info's own binding, and starts each visit on the top screen. Muninn
 * holds the permission to draw over other apps, which lets it start a visit from behind.
 */
@DeviceOnly
class AndroidBenchLink(
    private val context: Context,
    private val benchPackage: String,
) : BenchLink,
    AutoCloseable {
    private val service = MutableStateFlow<Messenger?>(null)

    /** Where the preparation in progress hears that the binding dropped. */
    @Volatile private var preparing: Channel<PrepareState>? = null

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName,
                binder: IBinder,
            ) {
                service.value = Messenger(binder)
            }

            override fun onServiceDisconnected(name: ComponentName) = dropped()

            override fun onBindingDied(name: ComponentName) = dropped()
        }

    private val bound =
        context.bindService(Intent().setClassName(benchPackage, BENCH_SERVICE), connection, Context.BIND_AUTO_CREATE)

    override suspend fun prepare(
        visit: SceneVisit,
        progress: (PrepareState) -> Unit,
    ): PrepareState {
        if (!bound) return PrepareState.Failed("Muninn Bench isn't installed")
        val states = Channel<PrepareState>(Channel.UNLIMITED)
        preparing = states
        try {
            val bench = withTimeoutOrNull(STATE_TIMEOUT_MS) { service.filterNotNull().first() }
            return if (bench == null) {
                PrepareState.Failed(STOPPED_ANSWERING)
            } else {
                send(bench, MSG_PREPARE, BenchJson.encode(visit), replies(states))
                follow(states, progress)
            }
        } finally {
            preparing = null
        }
    }

    private fun replies(states: Channel<PrepareState>): Messenger =
        Messenger(
            Handler(Looper.getMainLooper()) { message ->
                if (message.what == MSG_PREPARING) {
                    message.data.getString(KEY_JSON)?.let { states.trySend(decodedState(it)) }
                }
                true
            },
        )

    override fun launch(visit: SceneVisit): ReceiveChannel<VisitSignal> {
        val signals = Channel<VisitSignal>(Channel.UNLIMITED)
        // The events' Handler and the death notice share the main looper's queue.
        val handler = Handler(Looper.getMainLooper())
        var watching = false
        val events =
            Messenger(
                Handler(Looper.getMainLooper()) { message ->
                    val visitor = message.replyTo
                    if (message.what == MSG_SCENE_EVENT) {
                        // The first event links to the visit's process; a death goes through the
                        // same queue, so the events that came first are read first.
                        if (!watching && visitor != null) {
                            watching = true
                            watch(visitor.binder, handler, signals)
                        }
                        message.data.getString(KEY_JSON)?.let { signals.trySend(VisitSignal.Event(decodedEvent(it))) }
                    }
                    true
                },
            )
        val intent =
            Intent()
                .setClassName(benchPackage, VISIT_ACTIVITY)
                .putExtra(KEY_JSON, BenchJson.encode(visit))
                .putExtra(KEY_MESSENGER, events)
                // A fresh task each time, so a leftover task can't bring back an old visit's intent.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        try {
            context.startActivity(intent, options.toBundle())
        } catch (error: ActivityNotFoundException) {
            signals.trySend(VisitSignal.NotStarted(error.message ?: NOT_STARTED))
        } catch (error: SecurityException) {
            signals.trySend(VisitSignal.NotStarted(error.message ?: NOT_STARTED))
        }
        return signals
    }

    override fun clear() {
        service.value?.let { send(it, MSG_CLEAR, null, null) }
    }

    override fun close() {
        if (bound) context.unbindService(connection)
        service.value = null
    }

    private fun dropped() {
        service.value = null
        preparing?.trySend(PrepareState.Failed(STOPPED))
    }

    private suspend fun follow(
        states: Channel<PrepareState>,
        progress: (PrepareState) -> Unit,
    ): PrepareState {
        while (true) {
            val state =
                withTimeoutOrNull(STATE_TIMEOUT_MS) { states.receive() }
                    ?: return PrepareState.Failed(STOPPED_ANSWERING)
            if (state !is PrepareState.Downloading) return state
            progress(state)
        }
    }

    private fun send(
        to: Messenger,
        what: Int,
        json: String?,
        replyTo: Messenger?,
    ) {
        val message =
            Message.obtain(null, what).apply {
                json?.let { data = Bundle().apply { putString(KEY_JSON, it) } }
                this.replyTo = replyTo
            }
        try {
            to.send(message)
        } catch (_: RemoteException) {
            dropped()
        }
    }
}

private fun watch(
    binder: IBinder,
    handler: Handler,
    signals: Channel<VisitSignal>,
) {
    val died = { signals.trySend(VisitSignal.Died) }
    try {
        binder.linkToDeath({ handler.post { died() } }, 0)
    } catch (_: RemoteException) {
        // It already died.
        handler.post { died() }
    }
}

internal fun decodedState(text: String): PrepareState =
    try {
        BenchJson.decodePrepare(text)
    } catch (_: IllegalArgumentException) {
        PrepareState.Failed("Muninn Bench answered with something unreadable")
    }

internal fun decodedEvent(text: String): SceneEvent =
    try {
        BenchJson.decodeEvent(text)
    } catch (_: IllegalArgumentException) {
        SceneEvent.Failed("Muninn Bench answered with something unreadable")
    }
