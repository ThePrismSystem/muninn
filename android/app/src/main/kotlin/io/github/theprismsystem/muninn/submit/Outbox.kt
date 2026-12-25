package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.data.AtomicFiles
import io.github.theprismsystem.muninn.session.Submission
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.Clock

private const val SUFFIX = ".json"

/** Outbox files outlive the version that wrote them, so a field this version lacks is skipped. */
private val LOCAL = Json { ignoreUnknownKeys = true }

private fun AtomicFiles.sessionNames() = names().filter { it.endsWith(SUFFIX) }

/** The session in [name], or null when the file can't be read or decoded. */
private fun AtomicFiles.decodeSent(name: String): Sent? =
    try {
        read(name)?.let { LOCAL.decodeFromString(Sent.serializer(), it) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // A SerializationException is an IllegalArgumentException.
        null
    }

/** One send; a keystore or network failure leaves the session waiting rather than ending the sync. */
private fun Sender.attempt(submission: Submission): SentState =
    try {
        send(submission)
    } catch (_: GeneralSecurityException) {
        SentState.Waiting(WaitReason.SIGNING)
    } catch (_: ProviderException) {
        SentState.Waiting(WaitReason.SIGNING)
    } catch (_: IOException) {
        SentState.Waiting(WaitReason.OFFLINE)
    }

/**
 * Finished sessions, one file each, kept until the API has them and has checked them. Sends
 * and status checks block, so callers run them off the main thread.
 */
class Outbox internal constructor(
    private val files: AtomicFiles,
    api: Api,
    signer: Signer,
    identity: Identity,
    androidId: () -> String,
    private val clock: Clock,
) {
    constructor(
        dir: File,
        api: Api,
        signer: Signer,
        identity: Identity,
        androidId: () -> String,
        clock: Clock,
    ) : this(AtomicFiles(File(dir, "outbox")), api, signer, identity, androidId, clock)

    private val sender = Sender(api, signer, identity, androidId, clock)

    private fun write(sent: Sent) =
        files.replace(sent.submission.id + SUFFIX, Json.encodeToString(Sent.serializer(), sent))

    /** Saves where a session stands; if the disk refuses, the old state stays and the next sync tries again. */
    private fun keep(sent: Sent) {
        try {
            write(sent)
        } catch (_: IOException) {
        }
    }

    /** The ids of the files this version can't read, so the owner can discard them. */
    fun unreadable(): List<String> =
        files.sessionNames().filter { files.decodeSent(it) == null }.map { it.removeSuffix(SUFFIX) }

    private fun oldestFirst() =
        files.sessionNames().mapNotNull(files::decodeSent).sortedWith(
            compareBy<Sent> {
                it.addedAt
            }.thenBy { it.submission.id },
        )

    /** Newest first, as the Record screen lists them. */
    fun all(): List<Sent> = oldestFirst().reversed()

    fun add(submission: Submission) = clock.millis().let { write(Sent(submission, SentState.Waiting(), it, it)) }

    fun discard(id: String) = files.delete(id + SUFFIX)

    /** Tries every session that is waiting, each signed at this attempt's time. */
    fun sendWaiting(): List<Sent> {
        oldestFirst()
            .filter { it.state is SentState.Waiting }
            .forEach { keep(it.copy(state = sender.attempt(it.submission), updatedAt = clock.millis())) }
        return all()
    }

    /** Asks the API about every session it has that isn't settled yet. */
    fun refreshStatuses(): List<Sent> {
        oldestFirst()
            .filter { it.state is SentState.Received && !isFinal(it.state) }
            .forEach { sent ->
                val result = sender.status(sent.submission.id)
                val next =
                    when {
                        result is ApiResult.Ok -> receivedState(result.value)
                        result is ApiResult.Refused && result.error == ErrorCode.NOT_FOUND -> SentState.Lost
                        // Unreachable, or any other refusal: ask again at the next sync.
                        else -> null
                    }
                next?.let { keep(sent.copy(state = it, updatedAt = clock.millis())) }
            }
        return all()
    }

    /** Puts a lost session back to wait under [newId], since the server may still hold its old one. */
    fun resend(
        id: String,
        newId: String,
    ) {
        val sent = files.decodeSent(id + SUFFIX)?.takeIf { it.state == SentState.Lost } ?: return
        write(Sent(sent.submission.withId(newId), SentState.Waiting(), sent.addedAt, clock.millis()))
        if (newId != id) discard(id)
    }
}
