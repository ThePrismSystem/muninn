package io.github.theprismsystem.muninn.session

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
)

/** Where a session stands. */
@Serializable
sealed interface Step {
    /** Switching the player to the driver at [index], and cooling down first after the first. */
    @Serializable
    @SerialName("switch")
    data class Switch(
        val index: Int,
    ) : Step

    /** Playing the driver at [index], started at [startTempC]; its numbers come next. */
    @Serializable
    @SerialName("playing")
    data class Playing(
        val index: Int,
        val startTempC: Double,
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
)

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
}

fun Session.coolTarget(): Double = startTempC + COOL_TENTHS / TENTHS

/** Within a degree of the start, compared in the battery's tenths of a degree. */
fun Session.isCool(tempC: Double): Boolean = ((tempC - startTempC) * TENTHS).roundToInt() <= COOL_TENTHS

/** Two runs on two different drivers are enough to send. */
fun Session.canEnd(): Boolean = runs.map { driverId(it.driver) }.toSet().size >= 2

private fun Session.start(
    tempC: Double,
    waited: Boolean,
): Session {
    val step = step as? Step.Switch ?: return this
    val cool = step.index == 0 || !waited || isCool(tempC)
    return if (cool) copy(step = Step.Playing(step.index, tempC)) else this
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
        is Step.Playing -> copy(step = Step.Switch(at.index))
        is Step.Edit -> copy(step = Step.Done)
        else -> this
    }

/** The session after one of the owner's actions; an action that doesn't apply changes nothing. */
fun Session.after(action: FlowAction): Session =
    when (action) {
        is FlowAction.Ready -> start(action.tempC, waited = true)
        is FlowAction.SkipWait -> start(action.tempC, waited = false)
        is FlowAction.Save -> save(action)
        FlowAction.EndEarly -> if (canEnd() && step != Step.Done) copy(step = Step.Done) else this
        is FlowAction.ChangeAnswer ->
            if (step == Step.Done && action.index in runs.indices) copy(step = Step.Edit(action.index)) else this
        FlowAction.Back -> back()
    }
