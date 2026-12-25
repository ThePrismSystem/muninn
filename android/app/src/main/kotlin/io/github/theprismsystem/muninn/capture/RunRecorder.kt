package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.settingChanges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How long each driver plays before the capture, so a shader cache rebuilt by the switch fills again. */
const val WARM_UP_SECONDS = 30

private const val MS_PER_SECOND = 1_000L
private const val NS_PER_SECOND = 1_000_000_000L

/**
 * What to record: the player's packages, the frame rate its metrics are measured against, and
 * the Thor's settings as the session's Start read them.
 */
data class RunRequest(
    val packages: List<String>,
    val targetFps: Double,
    val read: DeviceSettings,
)

/** Why a run can't start: no layer of the player is drawing, or Shizuku isn't answering. */
enum class Blocker { NO_GAME, NO_SHIZUKU }

/** Where one run stands. */
sealed interface RunPhase {
    data object Idle : RunPhase

    /** Waiting for the owner to start the warm-up. */
    data object Armed : RunPhase

    /** Looking for the layer the game draws to. */
    data object Finding : RunPhase

    data class WarmingUp(
        val endsAtNs: Long,
    ) : RunPhase

    data class Recording(
        val startNs: Long,
        /** The average so far; null until two frames are in. */
        val averageFps: Double?,
    ) : RunPhase

    data class Blocked(
        val reason: Blocker,
    ) : RunPhase

    data class Finished(
        val capture: RunCapture,
    ) : RunPhase
}

/**
 * Records one run at a time: the search for the game's layer, the warm-up, the search again
 * and the minute's capture. [settings] reads the Thor's settings as the capture starts and ends,
 * null when it can't. [onFinished] runs once each time a capture ends, from here, so whoever
 * brings Muninn back doesn't have to see [RunPhase.Finished] before it's disarmed.
 */
class RunRecorder(
    private val capture: FrameCapture,
    private val nanoTime: () -> Long,
    private val temperature: suspend () -> Double,
    private val scope: CoroutineScope,
    private val settings: suspend () -> DeviceSettings? = { null },
    private val onFinished: () -> Unit = {},
) {
    /** One start of a run; a later start, arm or disarm makes it stale, and its updates are dropped. */
    private class Attempt(
        val request: RunRequest,
    ) {
        @Volatile var stopping = false
        var job: Job? = null
    }

    private val lock = Any()
    private val mutable = MutableStateFlow<RunPhase>(RunPhase.Idle)
    val phase: StateFlow<RunPhase> = mutable.asStateFlow()
    private var armed: RunRequest? = null
    private var attempt: Attempt? = null

    /** Waits for [request]'s start; the run already armed or under way for an equal request goes on. */
    fun arm(request: RunRequest) =
        synchronized(lock) {
            val live = mutable.value !is RunPhase.Idle && mutable.value !is RunPhase.Finished
            if (request == armed && live) return@synchronized
            cancel()
            armed = request
            mutable.value = RunPhase.Armed
        }

    fun start() =
        synchronized(lock) {
            val request = armed
            val ready = mutable.value == RunPhase.Armed || mutable.value is RunPhase.Blocked
            if (request == null || !ready) return@synchronized
            val next = Attempt(request)
            attempt = next
            mutable.value = RunPhase.Finding
            next.job = scope.launch { run(next) }
        }

    /** Before the capture, back to waiting; during it, the capture ends with the frames so far. */
    fun stop() =
        synchronized(lock) {
            when (mutable.value) {
                RunPhase.Finding, is RunPhase.WarmingUp -> {
                    cancel()
                    mutable.value = RunPhase.Armed
                }
                is RunPhase.Recording -> attempt?.stopping = true
                else -> Unit
            }
        }

    fun disarm() =
        synchronized(lock) {
            cancel()
            armed = null
            mutable.value = RunPhase.Idle
        }

    private fun cancel() {
        attempt?.job?.cancel()
        attempt = null
    }

    /** Moves to [next] if [of] is still the current attempt. */
    private fun update(
        of: Attempt,
        next: RunPhase,
    ): Boolean =
        synchronized(lock) {
            (attempt === of).also { if (it) mutable.value = next }
        }

    private suspend fun run(of: Attempt) {
        if (find(of) == null) return
        update(of, RunPhase.WarmingUp(nanoTime() + WARM_UP_SECONDS * NS_PER_SECOND))
        delay(WARM_UP_SECONDS * MS_PER_SECOND)
        val layer = find(of) ?: return
        val atStart = settings()
        val startTempC = temperature()
        val startNs = nanoTime()
        update(of, RunPhase.Recording(startNs, null))
        val result =
            capture.record(layer, CAPTURE_SECONDS * NS_PER_SECOND, stopped = { of.stopping }) { frames ->
                update(of, RunPhase.Recording(startNs, recordedMetrics(frames, of.request.targetFps)?.averageFps))
            }
        val endTempC = temperature()
        // A setting Muninn couldn't read here doesn't mark the run; the check before each run holds for those.
        val moved =
            listOfNotNull(atStart, settings()).any { now ->
                settingChanges(of.request.read, now).any { it.now != null }
            }
        val captured =
            when (result) {
                is Capture.Frames -> RunCapture(startTempC, endTempC, result.frameTimesNs, result.gaps)
                Capture.ShizukuLost -> RunCapture(startTempC, endTempC, emptyList(), gaps = 0, shizukuLost = true)
            }.copy(settingsMoved = moved)
        if (update(of, RunPhase.Finished(captured))) onFinished()
    }

    /** The game's layer, or null once the attempt is blocked on why there is none. */
    private suspend fun find(of: Attempt): String? =
        try {
            capture.findLayer(of.request.packages).also {
                if (it ==
                    null
                ) {
                    update(of, RunPhase.Blocked(Blocker.NO_GAME))
                }
            }
        } catch (_: ShellUnavailable) {
            update(of, RunPhase.Blocked(Blocker.NO_SHIZUKU))
            null
        }
}
