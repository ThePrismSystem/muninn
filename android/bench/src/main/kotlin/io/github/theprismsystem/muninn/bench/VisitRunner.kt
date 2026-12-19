package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

private const val ANSWER_TIMEOUT_MS = 60_000L
private const val DEATH_TIMEOUT_MS = 5_000L

/** What one load check needs: a scratch folder for libadrenotools, and the driver (null for stock). */
data class VisitRequest(
    val tmpDir: String,
    val driverDir: String?,
    val libraryName: String?,
)

/** What the :visit process does, in the order it happened. */
sealed interface VisitEvent {
    data class Answer(
        val json: String,
    ) : VisitEvent

    data object Died : VisitEvent
}

/** The :visit process: CheckService in a process of its own, which ends when it's unbound. */
interface VisitHost {
    /** Ends any :visit process a cancelled check left, and waits until it's gone. */
    suspend fun clearLeftovers()

    /** Binds CheckService and sends it the request. Events must arrive in the order they happened. */
    fun start(
        request: VisitRequest,
        events: (VisitEvent) -> Unit,
    )

    /** Unbinds, which ends the process. Safe to call twice. */
    fun stop()

    /** Ends the process at once. */
    fun kill()
}

/**
 * Runs each load check in a fresh :visit process, so a process never loads more than one driver:
 * it clears any process left over, sends the driver, and waits for the answer, the process's
 * death, or a minute. Whatever happens, even when the caller cancels, it ends the process
 * before it returns.
 */
class VisitRunner(
    private val host: VisitHost,
    private val tmpRoot: File,
) {
    suspend fun check(
        dir: File?,
        libraryName: String?,
    ): CheckOutcome {
        val tmp = tmpRoot.resolve(UUID.randomUUID().toString()).apply { mkdirs() }
        val events = Channel<VisitEvent>(Channel.UNLIMITED)
        var ended = false
        try {
            host.clearLeftovers()
            host.start(VisitRequest(tmp.path, dir?.path, libraryName)) { events.trySend(it) }
            val first = withTimeoutOrNull(ANSWER_TIMEOUT_MS) { events.receive() }
            host.stop()
            ended = first == VisitEvent.Died || (first != null && diesSoon(events))
            return when (first) {
                is VisitEvent.Answer -> LoadCheck.parse(first.json)
                VisitEvent.Died -> CheckOutcome.Fails("the driver crashed while loading")
                null -> CheckOutcome.Fails("the driver didn't answer within 60 seconds")
            }
        } finally {
            host.stop()
            if (!ended) host.kill()
            tmp.deleteRecursively()
        }
    }

    private suspend fun diesSoon(events: Channel<VisitEvent>): Boolean =
        withTimeoutOrNull(DEATH_TIMEOUT_MS) {
            while (events.receive() != VisitEvent.Died) {
                // A second answer can't come, but only a death ends the wait.
            }
            true
        } ?: false
}
