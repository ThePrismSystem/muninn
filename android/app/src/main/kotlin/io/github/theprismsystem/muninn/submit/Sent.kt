package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.Submission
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

    /** The API has it, with its status there as the API wrote it, so a later version that knows a
     *  new status can still read it. */
    @Serializable
    @SerialName("received")
    data class Received(
        val status: String,
        val issues: List<Issue> = emptyList(),
    ) : SentState {
        val known: SessionStatus get() = SessionStatus.of(status)
    }

    /** The server has no session with its id, or lost its file: only sending it again under a new id helps. */
    @Serializable
    @SerialName("lost")
    data object Lost : SentState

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
    val submission: Submission,
    val state: SentState,
    val addedAt: Long,
    val updatedAt: Long,
)
