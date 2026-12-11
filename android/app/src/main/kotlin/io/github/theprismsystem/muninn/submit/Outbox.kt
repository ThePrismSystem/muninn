package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.data.AtomicFiles
import io.github.theprismsystem.muninn.session.TypedSubmission
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Clock

private const val SUFFIX = ".json"

/**
 * Finished sessions, one file each, kept until the API has them and has checked them. Sends
 * and status checks block, so callers run them off the main thread.
 */
class Outbox(
    dir: File,
    api: Api,
    signer: Signer,
    identity: Identity,
    androidId: () -> String,
    private val clock: Clock,
) {
    private val files = AtomicFiles(File(dir, "outbox"))
    private val sender = Sender(api, signer, identity, androidId, clock)

    private fun now() = clock.millis()

    private fun write(sent: Sent) =
        files.replace(sent.submission.id + SUFFIX, Json.encodeToString(Sent.serializer(), sent))

    private fun stored(): List<Sent> =
        files
            .names()
            .filter { it.endsWith(SUFFIX) }
            .mapNotNull { name ->
                files.read(name)?.let { runCatching { Json.decodeFromString(Sent.serializer(), it) }.getOrNull() }
            }

    private fun oldestFirst() = stored().sortedWith(compareBy<Sent> { it.addedAt }.thenBy { it.submission.id })

    /** Newest first, as the Record screen lists them. */
    fun all(): List<Sent> = oldestFirst().reversed()

    fun add(submission: TypedSubmission) = now().let { write(Sent(submission, SentState.Waiting(), it, it)) }

    fun discard(id: String) = files.delete(id + SUFFIX)

    /** Tries every session that is waiting, each signed at this attempt's time. */
    fun sendWaiting(): List<Sent> {
        oldestFirst()
            .filter { it.state is SentState.Waiting }
            .forEach { write(it.copy(state = sender.send(it.submission), updatedAt = now())) }
        return all()
    }

    /** Asks the API about every session it has that isn't settled yet. */
    fun refreshStatuses(): List<Sent> {
        oldestFirst()
            .filter { it.state is SentState.Received && !isFinal(it.state) }
            .forEach { sent ->
                val result = sender.status(sent.submission.id)
                if (result is ApiResult.Ok) {
                    write(
                        sent.copy(
                            state = SentState.Received(result.value.status, result.value.issues),
                            updatedAt = now(),
                        ),
                    )
                }
            }
        return all()
    }
}
