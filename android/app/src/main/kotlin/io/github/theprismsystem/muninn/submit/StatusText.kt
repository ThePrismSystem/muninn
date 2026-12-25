package io.github.theprismsystem.muninn.submit

/** Why a catalog player's session is held. */
internal const val HELD_FOR_REVIEW = "Held for review, because it's far from other owners' results."

/** A status this version doesn't know stops the checks; a later version that knows it reads it again. */
private val FINAL = setOf(SessionStatus.ACCEPTED, SessionStatus.REFUSED, SessionStatus.HIDDEN, SessionStatus.UNKNOWN)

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
    when (state.known) {
        SessionStatus.PENDING -> "Sent. Checked within the hour."
        SessionStatus.ACCEPTED -> "Counted. It's in the results after tonight's update."
        SessionStatus.HELD -> held
        SessionStatus.HIDDEN -> "Hidden by the maintainer."
        SessionStatus.REFUSED -> "Refused: " + state.issues.joinToString("; ") { "${it.path} ${it.message}" }
        SessionStatus.UNKNOWN -> "Sent. Update Muninn to see where it stands."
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
        SentState.Lost -> "The server lost it. Send it again, under a new id."
    }

/** Whether a session's status can still change. */
fun isFinal(state: SentState): Boolean =
    when (state) {
        is SentState.Waiting -> false
        is SentState.Received -> state.known in FINAL
        is SentState.Failed, SentState.Lost -> true
    }
