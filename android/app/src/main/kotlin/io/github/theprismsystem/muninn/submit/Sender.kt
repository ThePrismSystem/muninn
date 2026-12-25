package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.Submission
import java.time.Clock
import java.time.Duration

private const val TOO_MANY = 429
private const val SERVER_ERRORS = 500

/** The API takes a signature 10 minutes either side of its clock; a minute is left for the request. */
private val MAX_CLOCK_OFFSET = Duration.ofMinutes(9)

/** Answers that mean the API doesn't know this key: register again, once. */
private val KEY_REJECTED = setOf(ErrorCode.UNKNOWN_DEVICE, ErrorCode.BAD_SIGNATURE)

/** What an answer other than Ok leaves a session as: waiting for something that passes, or failed. */
internal fun stateAfter(result: ApiResult<*>): SentState =
    when {
        result !is ApiResult.Refused -> SentState.Waiting(WaitReason.OFFLINE)
        result.error == ErrorCode.DAILY_LIMIT -> SentState.Waiting(WaitReason.DAILY_LIMIT)
        result.error == ErrorCode.REGISTRATION_LIMIT -> SentState.Waiting(WaitReason.NEW_DEVICES)
        result.error == ErrorCode.STALE_SIGNATURE -> SentState.Waiting(WaitReason.CLOCK)
        result.status == TOO_MANY || result.status >= SERVER_ERRORS -> SentState.Waiting(WaitReason.BUSY)
        else -> SentState.Failed(result.code)
    }

/** Registers the device when it must, then signs and uploads one session. */
internal class Sender(
    private val api: Api,
    private val signer: Signer,
    private val identity: Identity,
    private val androidId: () -> String,
    private val clock: Clock,
) {
    private fun register(): ApiResult<String> =
        api.register(signedRegistration(androidId(), signer, clock.instant())).also {
            if (it is ApiResult.Ok) identity.save(it.value)
        }

    private fun withKey(then: (String) -> SentState): SentState =
        when (val key = identity.deviceKey()?.let { ApiResult.Ok(it) } ?: register()) {
            is ApiResult.Ok -> then(key.value)
            else -> stateAfter(key)
        }

    private fun upload(
        submission: Submission,
        key: String,
        retry: Boolean,
    ): SentState {
        val result = api.upload(submission.id, key, signedUpload(submission, key, signer, clock.instant()))
        return when {
            result is ApiResult.Ok -> receivedState(result.value)
            retry && result is ApiResult.Refused && result.error in KEY_REJECTED -> {
                identity.clear()
                signer.reset()
                withKey { upload(submission, it, retry = false) }
            }
            else -> stateAfter(result)
        }
    }

    /**
     * Whether this phone's clock is too far from the server's for a signature to pass. Before the
     * server has answered anything, asking about the session tells its time. Offline, nothing is
     * known and the upload finds that out.
     */
    private fun clockTooFar(id: String): Boolean {
        val offset =
            api.clockOffset() ?: run {
                api.status(id)
                api.clockOffset()
            } ?: return false
        return offset.abs() > MAX_CLOCK_OFFSET
    }

    /** Signs and uploads [submission], unless the hourly check would refuse it for a wrong clock. */
    fun send(submission: Submission): SentState =
        if (clockTooFar(submission.id)) {
            SentState.Waiting(WaitReason.CLOCK)
        } else {
            withKey { upload(submission, it, retry = true) }
        }

    fun status(id: String): ApiResult<Received> = api.status(id)
}
