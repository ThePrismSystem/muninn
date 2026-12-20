package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.scene.cameraAt

/** A frame's GPU time when the driver gives none. */
const val NO_TIMING = -1L

private const val NS_PER_SECOND = 1_000_000_000L

/** The driver failed while drawing; the message says how. */
class RendererFailure(
    message: String,
) : Exception(message)

/**
 * What a failure means: the driver's, unless the visit had lost the screen by then, when losing
 * the surface is the likelier cause.
 */
fun failureOrInterruption(
    reason: String,
    interrupted: Boolean,
): SceneEvent = if (interrupted) SceneEvent.Interrupted else SceneEvent.Failed(reason)

/** Draws the scene one frame at a time. */
interface Renderer {
    /**
     * Draws one frame from [pose] (eye then target), with draws spread over [pipelinesInUse]
     * material pipelines, at [seconds] into the pass. Returns the GPU time of an earlier
     * finished frame in nanoseconds, or [NO_TIMING]. Throws [RendererFailure].
     */
    fun frame(
        pose: FloatArray,
        pipelinesInUse: Int,
        seconds: Float,
    ): Long

    /** Material pipelines built so far. */
    val pipelinesBuilt: Int

    /** Builds every material pipeline the path can use, waiting for each. Throws [RendererFailure]. */
    fun buildPipelines()
}

/**
 * Runs a visit's two passes at the target frame rate, each one lap of the camera path, and
 * reports each pass's warm-up, measured part and result through [send].
 */
class VisitLoop(
    private val visit: SceneVisit,
    private val renderer: Renderer,
    private val nanoTime: () -> Long,
    private val sleepUntil: (Long) -> Unit,
    private val interrupted: () -> Boolean,
    private val send: (SceneEvent) -> Unit,
) {
    private val work = visit.work
    private val warmUpNs = visit.warmUpSeconds * NS_PER_SECOND
    private val measuredNs = visit.measuredSeconds * NS_PER_SECOND
    private val lapSeconds = (visit.warmUpSeconds + visit.measuredSeconds).toDouble()

    fun run() {
        val problem = work.problem()
        if (problem != null) {
            send(SceneEvent.Failed(problem))
            return
        }
        try {
            if (PassKind.entries.all { runPass(it) }) send(SceneEvent.Done)
        } catch (failure: RendererFailure) {
            send(failureOrInterruption(failure.message ?: "the driver failed", interrupted()))
        }
    }

    /** Runs one pass; false when the visit lost the screen. */
    private fun runPass(pass: PassKind): Boolean {
        // The steady pass draws with every pipeline built, so none is built or skipped while it runs.
        if (pass == PassKind.STEADY) renderer.buildPipelines()
        val clock = PassClock(warmUpNs, measuredNs, work.basePipelines, work.pipelines)
        val pacer = Pacer(work.targetFps)
        val start = nanoTime()
        val builtBefore = renderer.pipelinesBuilt
        val gpuTimes = mutableListOf<Long>()
        var measuring = false
        var frames = 0
        var last: Long? = null
        send(SceneEvent.Warming(pass, start))
        while (true) {
            if (interrupted()) {
                send(SceneEvent.Interrupted)
                return false
            }
            val due = pacer.next(nanoTime(), last)
            sleepUntil(due)
            last = due
            val elapsed = nanoTime() - start
            val phase = clock.phase(elapsed)
            if (phase == PassPhase.DONE) break
            if (phase == PassPhase.MEASURING && !measuring) {
                measuring = true
                send(SceneEvent.Measuring(pass, start + warmUpNs, start + warmUpNs + measuredNs))
            }
            val seconds = elapsed.toDouble() / NS_PER_SECOND
            val gpuNs = renderer.frame(cameraAt(seconds, lapSeconds), clock.pipelinesInUse(elapsed), seconds.toFloat())
            if (measuring) {
                frames += 1
                if (gpuNs >= 0) gpuTimes += gpuNs
            }
        }
        val median = gpuTimes.sorted().getOrNull(gpuTimes.size / 2)
        send(SceneEvent.PassDone(pass, frames, median, renderer.pipelinesBuilt - builtBefore))
        return true
    }
}
