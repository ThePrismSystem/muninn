package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.capture.RunCapture
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** How far above the session's starting temperature the next driver may start. */
private const val COOL_TENTHS = 10
private const val TENTHS = 10.0

/** What a session fixes at Start and sends with every run. */
@Serializable
data class SessionInfo(
    val console: String,
    val player: String,
    val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
    val thorModel: String,
    val gpu: String,
    val androidBuild: String,
    val playerVersion: String,
    /** What Muninn read from the Thor at Start, never what the owner picked; empty in older sessions. */
    val read: DeviceSettings = DeviceSettings(),
    /** The app recorded when the catalog lacks it; [player] is then "other". */
    val app: RequestedApp? = null,
)

/** Where a session stands. */
@Serializable
sealed interface Step {
    /**
     * Switching the player to the driver at [index], and cooling down first after the first, or
     * before recording the same driver [again].
     */
    @Serializable
    @SerialName("switch")
    data class Switch(
        val index: Int,
        val again: Boolean = false,
    ) : Step

    /**
     * Playing the driver at [index], started at [startTempC]; its numbers come next. [again] is
     * the [Switch] it came from, so Back returns to the same heading and cooldown.
     */
    @Serializable
    @SerialName("playing")
    data class Playing(
        val index: Int,
        val startTempC: Double,
        val again: Boolean = false,
    ) : Step

    /** A recorded run of the driver at [index] captured, waiting for the owner's answer. */
    @Serializable
    @SerialName("captured")
    data class Captured(
        val index: Int,
        val capture: RunCapture,
    ) : Step

    @Serializable
    @SerialName("done")
    data object Done : Step

    /** Changing the answers of the run at [index], then back to Done. */
    @Serializable
    @SerialName("edit")
    data class Edit(
        val index: Int,
    ) : Step
}

/** How a session's numbers come in: typed from the player's overlay, or recorded by Muninn. */
@Serializable
enum class Entry {
    @SerialName("typed")
    TYPED,

    @SerialName("recorded")
    RECORDED,
}

/** A session in progress, saved after every step so it outlives the app. */
@Serializable
data class Session(
    val id: String,
    val info: SessionInfo,
    val order: List<DriverRef>,
    val startTempC: Double,
    val runs: List<Run>,
    val step: Step,
    val entry: Entry = Entry.TYPED,
    /**
     * Recorded runs whose capture missed part of the minute, had gaps or lost Shizuku. They can
     * only have crashed, so their answer can't change; a whole capture saved as crashed can.
     */
    val incompleteRuns: Set<Int> = emptySet(),
) {
    init {
        // A run of the other kind would be dropped from the submission, so none can be added.
        require(runs.all { if (entry == Entry.TYPED) it is TypedRun else it is RecordedRun }) {
            "A ${entry.name.lowercase()} session holds only ${entry.name.lowercase()} runs"
        }
    }
}

sealed interface FlowAction {
    /** "Ready when it's cool": starts the run once the device is cool enough. */
    data class Ready(
        val tempC: Double,
    ) : FlowAction

    data class SkipWait(
        val tempC: Double,
    ) : FlowAction

    data class Save(
        val average: String,
        val low: String,
        val glitches: Glitches?,
        val tempC: Double,
    ) : FlowAction

    data object EndEarly : FlowAction

    data class ChangeAnswer(
        val index: Int,
    ) : FlowAction

    data object Back : FlowAction

    /** A recorded run's capture came back. */
    data class Captured(
        val capture: RunCapture,
    ) : FlowAction

    /** The answer for a recorded run: the one just captured, or one being changed. */
    data class Answer(
        val glitches: Glitches,
    ) : FlowAction

    /** The run just captured crashed, however much of it was recorded. */
    data object Crashed : FlowAction

    /** Records the driver just captured again, after the cooldown. */
    data object Again : FlowAction
}

fun Session.coolTarget(): Double = startTempC + COOL_TENTHS / TENTHS

/** Within a degree of the start, compared in the battery's tenths of a degree. */
fun Session.isCool(tempC: Double): Boolean = ((tempC - startTempC) * TENTHS).roundToInt() <= COOL_TENTHS

/** A finished run's answers can change, except a recorded run's crash: it may not cover the minute. */
fun Session.canChangeAnswer(index: Int): Boolean =
    step == Step.Done &&
        index in runs.indices &&
        index !in incompleteRuns

/** Two runs on two different drivers are enough to send. */
fun Session.canEnd(): Boolean = runs.map { driverId(it.driver) }.toSet().size >= 2

private fun Session.start(
    tempC: Double,
    waited: Boolean,
): Session {
    val step = step as? Step.Switch ?: return this
    val cool = step.index == 0 && !step.again || !waited || isCool(tempC)
    return if (cool) copy(step = Step.Playing(step.index, tempC, step.again)) else this
}

private fun Session.saved(
    average: Double,
    low: Double?,
    glitches: Glitches,
    tempC: Double,
): Session =
    when (val at = step) {
        is Step.Playing -> {
            val run = TypedRun(order[at.index], at.index, at.startTempC, tempC, glitches, average, low)
            val next = at.index + 1
            copy(runs = runs + run, step = if (next < order.size) Step.Switch(next) else Step.Done)
        }
        is Step.Edit -> {
            val edited =
                (runs[at.index] as? TypedRun)?.copy(glitches = glitches, averageFps = average, onePercentLowFps = low)
            if (edited == null) {
                this
            } else {
                copy(runs = runs.mapIndexed { index, run -> if (index == at.index) edited else run }, step = Step.Done)
            }
        }
        else -> this
    }

private fun Session.save(action: FlowAction.Save): Session {
    val average = parseFps(action.average)
    val glitches = action.glitches
    val issues = numbersIssues(action.average, action.low, glitches)
    return if (average == null || glitches == null || issues.isNotEmpty()) {
        this
    } else {
        saved(average, parseFps(action.low), glitches, action.tempC)
    }
}

private fun Session.back(): Session =
    when (val at = step) {
        is Step.Playing -> copy(step = Step.Switch(at.index, at.again))
        is Step.Edit -> copy(step = Step.Done)
        else -> this
    }

/** The session after one of the owner's actions; an action that doesn't apply changes nothing. */
fun Session.after(action: FlowAction): Session =
    when (action) {
        is FlowAction.Ready -> start(action.tempC, waited = true)
        is FlowAction.SkipWait -> start(action.tempC, waited = false)
        is FlowAction.Save -> if (entry == Entry.TYPED) save(action) else this
        FlowAction.EndEarly -> if (canEnd() && step != Step.Done) copy(step = Step.Done) else this
        is FlowAction.ChangeAnswer -> if (canChangeAnswer(action.index)) copy(step = Step.Edit(action.index)) else this
        FlowAction.Back -> back()
        is FlowAction.Captured, is FlowAction.Answer, FlowAction.Crashed, FlowAction.Again ->
            if (entry == Entry.RECORDED) recordedAfter(action) else this
    }
