package io.github.theprismsystem.muninn.submit

/** Why a catalog player's session is held. */
internal const val HELD_FOR_REVIEW = "Held for review, because it's far from other owners' results."

private val FINAL = setOf("accepted", "refused", "hidden")

private fun waitingText(reason: WaitReason?): String =
    when (reason) {
        null -> "Waiting to send"
        WaitReason.OFFLINE -> "Waiting to send. Muninn couldn't reach the server."
        WaitReason.BUSY -> "Waiting to send. The server is busy, so Muninn tries again later."
        WaitReason.DAILY_LIMIT -> "Waiting to send. This Thor has sent 20 sessions today."
        WaitReason.NEW_DEVICES -> "Waiting to send. Too many new devices signed up from this network today."
        WaitReason.CLOCK -> "Waiting to send. Check the Thor's date and time."
        WaitReason.SIGNING -> "Waiting to send. Muninn couldn't sign it on this Thor, so it tries again later."
    }

private fun receivedText(
    state: SentState.Received,
    held: String,
): String =
    when (state.status) {
        "pending" -> "Sent. Checked within the hour."
        "accepted" -> "Counted. It's in the results after tonight's update."
        "held" -> held
        "hidden" -> "Hidden by the maintainer."
        "refused" -> "Refused: " + state.issues.joinToString("; ") { "${it.path} ${it.message}" }
        else -> "Sent"
    }

/** A sentence for where a session stands, as the Record screen lists it; [held] is the one for a held session. */
fun statusText(
    state: SentState,
    held: String = HELD_FOR_REVIEW,
): String =
    when (state) {
        is SentState.Waiting -> waitingText(state.reason)
        is SentState.Received -> receivedText(state, held)
        is SentState.Failed -> "Couldn't be sent (${state.code})."
    }

/** Whether a session's status can still change. */
fun isFinal(state: SentState): Boolean =
    when (state) {
        is SentState.Waiting -> false
        is SentState.Received -> state.status in FINAL
        is SentState.Failed -> true
    }
