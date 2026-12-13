package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.TypedSubmission
import java.time.Clock

private const val TOO_MANY = 429
private const val SERVER_ERRORS = 500

/** Answers that mean the API doesn't know this key: register again, once. */
private val KEY_REJECTED = setOf("unknown_device", "bad_signature")

/** What an answer other than Ok leaves a session as: waiting for something that passes, or failed. */
internal fun stateAfter(result: ApiResult<*>): SentState =
    when {
        result !is ApiResult.Refused -> SentState.Waiting(WaitReason.OFFLINE)
        result.code == "daily_limit" -> SentState.Waiting(WaitReason.DAILY_LIMIT)
        result.code == "registration_limit" -> SentState.Waiting(WaitReason.NEW_DEVICES)
        result.code == "stale_signature" -> SentState.Waiting(WaitReason.CLOCK)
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
        submission: TypedSubmission,
        key: String,
        retry: Boolean,
    ): SentState {
        val result = api.upload(submission.id, key, signedUpload(submission, key, signer, clock.instant()))
        return when {
            result is ApiResult.Ok -> SentState.Received(result.value.status, result.value.issues)
            retry && result is ApiResult.Refused && result.code in KEY_REJECTED -> {
                identity.clear()
                signer.reset()
                withKey { upload(submission, it, retry = false) }
            }
            else -> stateAfter(result)
        }
    }

    fun send(submission: TypedSubmission): SentState = withKey { upload(submission, it, retry = true) }

    fun status(id: String): ApiResult<Received> = api.status(id)
}
