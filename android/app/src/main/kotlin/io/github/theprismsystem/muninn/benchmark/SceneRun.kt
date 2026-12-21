package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.capture.Capture
import io.github.theprismsystem.muninn.capture.FrameCapture
import io.github.theprismsystem.muninn.capture.LIST_LAYERS
import io.github.theprismsystem.muninn.capture.RecordedMetrics
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.coversWindow
import io.github.theprismsystem.muninn.capture.recordedMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CopyOnWriteArrayList

private const val SIGNAL_TIMEOUT_MS = 90_000L
private const val SEARCH_INTERVAL_MS = 500L
private const val SEARCHES_PER_SECOND = 2

/** Looks once the visit says it is measuring, for a driver whose first frame came late. */
private const val LATE_SEARCHES = 4
private const val SAMPLE_INTERVAL_MS = 1_000L
private const val SECONDS_PER_MINUTE = 60.0

private const val NO_FRAMES = "Muninn couldn't find the scene's frames"
private const val SHIZUKU_LOST = "Shizuku stopped answering"

/** What reaches Muninn from a visit. */
sealed interface VisitSignal {
    data class Event(
        val event: SceneEvent,
    ) : VisitSignal

    /** The visit's process ended. */
    data object Died : VisitSignal

    /** The visit never began, for [reason]. */
    data class NotStarted(
        val reason: String,
    ) : VisitSignal
}

/** Muninn's side of Muninn Bench's visits. */
interface BenchLink {
    /** Gets the scene and the visit's driver ready, reporting downloads; ends Ready or Failed. */
    suspend fun prepare(
        visit: SceneVisit,
        progress: (PrepareState) -> Unit,
    ): PrepareState

    /** Starts the visit on screen; its signals arrive on the channel. */
    fun launch(visit: SceneVisit): ReceiveChannel<VisitSignal>

    /** Ends any visit still running. */
    fun clear()
}

sealed interface VisitStage {
    data class Preparing(
        val state: PrepareState.Downloading,
    ) : VisitStage

    data object Loading : VisitStage

    data class Warming(
        val pass: PassKind,
    ) : VisitStage

    data class Measuring(
        val pass: PassKind,
    ) : VisitStage
}

/** A pass's frames as Muninn captured them; complete when no poll fell behind and they span the pass. */
data class PassCapture(
    val metrics: RecordedMetrics?,
    val complete: Boolean,
)

data class PassResult(
    val capture: PassCapture,
    /** What the visit itself counted. */
    val reported: SceneEvent.PassDone,
    val gpu: GpuWatch,
    val batteryTempC: Double,
)

sealed interface VisitOutcome {
    data class Measured(
        val properties: DriverProperties,
        val first: PassResult,
        val steady: PassResult,
    ) : VisitOutcome {
        /** From the steady pass, where pipelines are built and the GPU is warm. */
        val averageFps: Double?
            get() = steady.capture.metrics?.averageFps

        /** From the steady pass. */
        val onePercentLowFps: Double?
            get() = steady.capture.metrics?.onePercentLowFps

        /** From the first pass, where new pipelines compile while the frames are measured. */
        val stuttersPerMinute: Double?
            get() = first.capture.metrics?.let { it.stutters * SECONDS_PER_MINUTE / it.durationS }
    }

    data class Failed(
        val reason: String,
    ) : VisitOutcome

    /** The visit lost the screen, so the run stops. */
    data object Interrupted : VisitOutcome
}

/** A pass's capture and the GPU samples taken alongside it. */
private class Measure(
    val captured: Capture,
    val durationNs: Long,
    val samples: List<GpuSample>,
)

/**
 * Runs one visit: Muninn Bench prepares and draws the scene, while Muninn records the visit's
 * frames from SurfaceFlinger and samples the GPU through [shell].
 */
class SceneRun(
    private val bench: BenchLink,
    private val capture: FrameCapture,
    private val shell: Shell,
    private val batteryTempC: suspend () -> Double,
    private val benchPackage: String,
    private val signalTimeoutMs: Long = SIGNAL_TIMEOUT_MS,
) {
    private val sampler = GpuSampler(shell)

    suspend fun run(
        visit: SceneVisit,
        stage: (VisitStage) -> Unit,
    ): VisitOutcome {
        val problem = shizukuProblem() ?: prepareProblem(visit, stage)
        if (problem != null) return VisitOutcome.Failed(problem)
        val signals = bench.launch(visit)
        var measured = false
        try {
            val outcome =
                coroutineScope {
                    try {
                        Reading(visit, stage, this).read(signals)
                    } finally {
                        coroutineContext.cancelChildren()
                    }
                }
            measured = outcome is VisitOutcome.Measured
            return outcome
        } finally {
            // Anything but a finished visit leaves it on screen, so end it.
            if (!measured) bench.clear()
        }
    }

    private suspend fun shizukuProblem(): String? =
        try {
            shell.run(LIST_LAYERS)
            null
        } catch (_: ShellUnavailable) {
            "Shizuku isn't running"
        }

    private suspend fun prepareProblem(
        visit: SceneVisit,
        stage: (VisitStage) -> Unit,
    ): String? {
        val end = bench.prepare(visit) { if (it is PrepareState.Downloading) stage(VisitStage.Preparing(it)) }
        return (end as? PrepareState.Failed)?.reason
    }

    /** Follows one visit's signals to its outcome. */
    private inner class Reading(
        private val visit: SceneVisit,
        private val stage: (VisitStage) -> Unit,
        private val scope: CoroutineScope,
    ) {
        private var properties: DriverProperties? = null
        private var layer: String? = null
        private var measuring: Deferred<Measure>? = null
        private val results = mutableMapOf<PassKind, PassResult>()

        suspend fun read(signals: ReceiveChannel<VisitSignal>): VisitOutcome {
            while (true) {
                val signal =
                    withTimeoutOrNull(signalTimeoutMs) { signals.receiveCatching().getOrNull() }
                        ?: return VisitOutcome.Failed("Muninn Bench stopped answering")
                val outcome =
                    when (signal) {
                        is VisitSignal.NotStarted -> VisitOutcome.Failed(signal.reason)
                        VisitSignal.Died -> VisitOutcome.Failed("the driver crashed the visit")
                        is VisitSignal.Event -> handle(signal.event)
                    }
                if (outcome != null) return outcome
            }
        }

        private suspend fun handle(event: SceneEvent): VisitOutcome? =
            when (event) {
                SceneEvent.Started -> null.also { stage(VisitStage.Loading) }
                is SceneEvent.Loaded -> null.also { properties = event.properties }
                is SceneEvent.Warming -> warming(event)
                is SceneEvent.Measuring -> found(event)
                is SceneEvent.PassDone -> passDone(event)
                is SceneEvent.Failed -> VisitOutcome.Failed(event.reason)
                SceneEvent.Interrupted -> VisitOutcome.Interrupted
                SceneEvent.Done -> done()
            }

        private suspend fun warming(event: SceneEvent.Warming): VisitOutcome? {
            stage(VisitStage.Warming(event.pass))
            return searchUnlessFound(visit.warmUpSeconds * SEARCHES_PER_SECOND)
        }

        private suspend fun found(event: SceneEvent.Measuring): VisitOutcome? =
            searchUnlessFound(LATE_SEARCHES) ?: measuring(event)

        /** Looks for the visit's layer unless it was found already; fails only when Shizuku goes. */
        private suspend fun searchUnlessFound(tries: Int): VisitOutcome? =
            try {
                if (layer == null) layer = search(tries)
                null
            } catch (_: ShellUnavailable) {
                VisitOutcome.Failed(SHIZUKU_LOST)
            }

        /** The visit's layer, looked for [tries] times half a second apart; null when it never drew. */
        private suspend fun search(tries: Int): String? {
            repeat(tries) {
                capture.findLayer(listOf(benchPackage))?.let { return it }
                delay(SEARCH_INTERVAL_MS)
            }
            return null
        }

        private fun measuring(event: SceneEvent.Measuring): VisitOutcome? {
            stage(VisitStage.Measuring(event.pass))
            val found = layer ?: return VisitOutcome.Failed(NO_FRAMES)
            measuring = scope.async { measure(found, event.startNs, event.endNs - event.startNs) }
            return null
        }

        private suspend fun measure(
            layer: String,
            startNs: Long,
            durationNs: Long,
        ): Measure =
            coroutineScope {
                val samples = CopyOnWriteArrayList<GpuSample>()
                val sampling =
                    launch {
                        while (true) {
                            samples += sampler.sample()
                            delay(SAMPLE_INTERVAL_MS)
                        }
                    }
                val captured = capture.record(layer, durationNs, startNs = startNs)
                sampling.cancel()
                Measure(captured, durationNs, samples.toList())
            }

        private suspend fun passDone(event: SceneEvent.PassDone): VisitOutcome? {
            val measure = measuring?.await()
            measuring = null
            return when (val captured = measure?.captured) {
                null -> VisitOutcome.Failed(NO_FRAMES)
                Capture.ShizukuLost -> VisitOutcome.Failed(SHIZUKU_LOST)
                is Capture.Frames -> {
                    val frames = captured.frameTimesNs
                    val complete = captured.gaps == 0 && coversWindow(frames, measure.durationNs)
                    val metrics = recordedMetrics(frames, visit.work.targetFps.toDouble())
                    results[event.pass] =
                        PassResult(PassCapture(metrics, complete), event, watch(measure.samples), batteryTempC())
                    null
                }
            }
        }

        private fun done(): VisitOutcome {
            val found = properties
            val first = results[PassKind.FIRST]
            val steady = results[PassKind.STEADY]
            return if (found != null && first != null && steady != null) {
                VisitOutcome.Measured(found, first, steady)
            } else {
                VisitOutcome.Failed("the visit ended before both passes")
            }
        }
    }
}
