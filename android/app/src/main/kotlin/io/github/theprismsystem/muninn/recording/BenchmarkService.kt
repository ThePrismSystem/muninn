package io.github.theprismsystem.muninn.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.theprismsystem.muninn.BuildConfig
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.benchmark.AndroidBenchLink
import io.github.theprismsystem.muninn.benchmark.BenchmarkRun
import io.github.theprismsystem.muninn.benchmark.BenchmarkState
import io.github.theprismsystem.muninn.benchmark.PlannedVisit
import io.github.theprismsystem.muninn.benchmark.SceneRun
import io.github.theprismsystem.muninn.device.AndroidDeviceFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private const val NOTIFICATION_ID = 2
private const val CHANNEL = "benchmark"
private const val EXTRA_VISITS = "visits"
private const val EXTRA_WORK_OVERRIDE = "workOverride"
private const val ACTION_STOP = "io.github.theprismsystem.muninn.STOP_BENCHMARK"
private val visitList = ListSerializer(PlannedVisit.serializer())

/**
 * Runs the scene benchmark in the foreground, one visit after another, and publishes its state
 * to [state]. Stops once the run ends or Stop benchmark is pressed.
 */
@DeviceOnly
class BenchmarkService : LifecycleService() {
    private var run: Job? = null

    override fun onCreate() {
        super.onCreate()
        // In the foreground before anything can stop the service.
        goForeground()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        super.onStartCommand(intent, flags, startId)
        goForeground()
        when {
            intent?.action == ACTION_STOP -> run?.cancel() ?: stopSelf()
            run == null ->
                start(
                    intent?.getStringExtra(EXTRA_VISITS)?.let { Json.decodeFromString(visitList, it) },
                    intent?.getBooleanExtra(EXTRA_WORK_OVERRIDE, false) == true,
                )
        }
        return START_NOT_STICKY
    }

    private fun start(
        visits: List<PlannedVisit>?,
        workOverride: Boolean,
    ) {
        if (visits.isNullOrEmpty()) return stopSelf()
        val link = AndroidBenchLink(this, BuildConfig.BENCH_PACKAGE)
        val parts = Recorders.get(this)
        val facts = AndroidDeviceFacts(this, readDebugSoc = BuildConfig.DEBUG)
        val scene = SceneRun(link, parts.capture, parts.shell, { facts.batteryTempC() }, BuildConfig.BENCH_PACKAGE)
        val benchmark = BenchmarkRun(scene::run) { current.value = it }
        val job = lifecycleScope.launch(Dispatchers.Default) { benchmark.run(visits, workOverride) }
        job.invokeOnCompletion {
            link.close()
            stopSelf()
        }
        run = job
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.benchmark_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Recorders.backToMuninn(this), PendingIntent.FLAG_IMMUTABLE)
        val notification =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_run)
                .setContentTitle(getString(R.string.benchmark_notification))
                .setContentIntent(open)
                .setOngoing(true)
                .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private val current = MutableStateFlow(BenchmarkState(false, emptyList()))

        /** The run in progress, or the last one, for the life of Muninn's process. */
        val state: StateFlow<BenchmarkState> = current.asStateFlow()

        fun start(
            context: Context,
            visits: List<PlannedVisit>,
            workOverride: Boolean,
        ) {
            val intent =
                Intent(context, BenchmarkService::class.java)
                    .putExtra(EXTRA_VISITS, Json.encodeToString(visitList, visits))
                    .putExtra(EXTRA_WORK_OVERRIDE, workOverride)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startForegroundService(Intent(context, BenchmarkService::class.java).setAction(ACTION_STOP))
        }
    }
}
