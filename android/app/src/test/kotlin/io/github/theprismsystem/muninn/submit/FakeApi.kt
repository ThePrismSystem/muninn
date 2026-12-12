package io.github.theprismsystem.muninn.submit

import java.security.KeyStoreException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Answers each call from its own queue and records what it was sent. */
class FakeApi : Api {
    val registrations = ArrayDeque<ApiResult<String>>()
    val uploads = ArrayDeque<ApiResult<Received>>()
    val statuses = ArrayDeque<ApiResult<Received>>()
    val registered = mutableListOf<SignedBody>()
    val uploaded = mutableListOf<Triple<String, String, SignedBody>>()
    val asked = mutableListOf<String>()

    override fun register(body: SignedBody): ApiResult<String> {
        registered += body
        return registrations.removeFirstOrNull() ?: ApiResult.Unreachable("no answer queued")
    }

    override fun upload(
        id: String,
        deviceKey: String,
        body: SignedBody,
    ): ApiResult<Received> {
        uploaded += Triple(id, deviceKey, body)
        return uploads.removeFirstOrNull() ?: ApiResult.Unreachable("no answer queued")
    }

    override fun status(id: String): ApiResult<Received> {
        asked += id
        return statuses.removeFirstOrNull() ?: ApiResult.Unreachable("no answer queued")
    }
}

/** A keystore that refuses every use, as a broken one would. */
class FailingSigner : Signer {
    override fun publicKey(): ByteArray = throw KeyStoreException("refused")

    override fun sign(bytes: ByteArray): ByteArray = throw KeyStoreException("refused")

    override fun reset(): Unit = throw KeyStoreException("refused")
}

/** A clock the test moves by hand. */
class MovableClock(
    var now: Instant = Instant.parse("2026-12-11T20:15:30Z"),
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = now
}
