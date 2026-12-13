package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.TypedSubmission
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Why a session hasn't gone yet; each passes on its own, so the outbox tries again. */
@Serializable
enum class WaitReason { OFFLINE, BUSY, DAILY_LIMIT, NEW_DEVICES, CLOCK, SIGNING }

/** Where a finished session stands. */
@Serializable
sealed interface SentState {
    @Serializable
    @SerialName("waiting")
    data class Waiting(
        val reason: WaitReason? = null,
    ) : SentState

    /** The API has it, with its status there ("pending", "accepted", "held", "refused" or "hidden"). */
    @Serializable
    @SerialName("received")
    data class Received(
        val status: String,
        val issues: List<Issue> = emptyList(),
    ) : SentState

    /** The API refused the request itself, so sending it again can't help. */
    @Serializable
    @SerialName("failed")
    data class Failed(
        val code: String,
    ) : SentState
}

/** A session in the outbox; the times are epoch milliseconds. */
@Serializable
data class Sent(
    val submission: TypedSubmission,
    val state: SentState,
    val addedAt: Long,
    val updatedAt: Long,
)
