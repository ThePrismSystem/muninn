package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.capture.complete

/** The run captured at [at] added with [glitches], then the next driver, or Done after the last. */
private fun Session.added(
    at: Step.Captured,
    glitches: Glitches,
): Session {
    val capture = at.capture
    val run =
        RecordedRun(order[at.index], at.index, capture.startTempC, capture.endTempC, glitches, capture.frameTimesNs)
    val next = at.index + 1
    return copy(
        runs = runs + run,
        step = if (next < order.size) Step.Switch(next) else Step.Done,
        incompleteRuns = if (capture.complete()) incompleteRuns else incompleteRuns + at.index,
    )
}

/** Only a capture that covers the minute takes an answer; an incomplete one can only have crashed. */
private fun Session.answered(glitches: Glitches): Session =
    when (val at = step) {
        is Step.Captured -> if (at.capture.complete()) added(at, glitches) else this
        is Step.Edit ->
            (runs[at.index] as? RecordedRun)?.let { run ->
                val changed = run.copy(glitches = glitches)
                copy(runs = runs.mapIndexed { index, old -> if (index == at.index) changed else old }, step = Step.Done)
            } ?: this
        else -> this
    }

/** A recorded session after one of the actions only recorded sessions take. */
internal fun Session.recordedAfter(action: FlowAction): Session {
    val playing = step as? Step.Playing
    val captured = step as? Step.Captured
    return when {
        action is FlowAction.Captured && playing != null -> copy(step = Step.Captured(playing.index, action.capture))
        action is FlowAction.Answer -> answered(action.glitches)
        action == FlowAction.Crashed && captured != null -> added(captured, Glitches.CRASHED)
        action == FlowAction.Again && captured != null -> copy(step = Step.Switch(captured.index, again = true))
        else -> this
    }
}
