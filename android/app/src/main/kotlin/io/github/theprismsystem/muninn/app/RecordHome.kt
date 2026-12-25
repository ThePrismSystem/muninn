package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.results.formatTime
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.RequestedApp
import io.github.theprismsystem.muninn.session.lists
import io.github.theprismsystem.muninn.submit.HELD_FOR_REVIEW
import io.github.theprismsystem.muninn.submit.Sent
import io.github.theprismsystem.muninn.submit.SentState
import io.github.theprismsystem.muninn.submit.statusText
import java.time.Instant
import java.time.ZoneId

private val CATALOG_LOADING = StatusMessage("Loading the driver catalog", "The first time takes a few seconds.", null)

private fun catalogFailed(failure: Failure): StatusMessage =
    when (failure) {
        Failure.UNREACHABLE ->
            StatusMessage(
                "Couldn't load the driver catalog",
                "Muninn needs it to set up a session. Check the connection, then try again.",
                StatusAction.RETRY,
            )
        Failure.BAD_DATA ->
            StatusMessage(
                "The driver catalog didn't finish downloading",
                "It came through damaged or cut off. Trying again usually fixes it.",
                StatusAction.RETRY,
            )
        Failure.NEWER_FORMAT ->
            StatusMessage(
                "The driver catalog needs a newer version of Muninn",
                "Update the app to set up a session.",
                StatusAction.UPDATE,
            )
    }

/** What Record says in place of a session while the catalog loads or after it failed. */
fun catalogStatus(state: SessionState): StatusMessage? {
    val failure = state.catalogFailure
    return when {
        state.data != null -> null
        failure != null && !state.loading -> catalogFailed(failure)
        else -> CATALOG_LOADING
    }
}

/** A session in the outbox, as the Record screen lists it. */
data class SentRow(
    val id: String,
    val game: String,
    val detail: String,
    val status: String,
    val canDiscard: Boolean,
    val canResend: Boolean = false,
)

/** What a held session waits for: its app to join the catalog, or the maintainer. */
internal fun heldText(
    app: RequestedApp?,
    catalog: Catalog?,
): String =
    when {
        app == null -> HELD_FOR_REVIEW
        catalog?.lists(app) == true -> "Held for the maintainer to check."
        else -> "Held until ${app.name} is in the catalog."
    }

fun sentRows(
    sent: List<Sent>,
    catalog: Catalog?,
    zone: ZoneId,
): List<SentRow> =
    sent.map { item ->
        val submission = item.submission
        val game = catalog?.games?.find { it.id == submission.game }?.title ?: submission.game
        val player = submission.app?.name ?: catalog?.playerOf(submission.player)?.name ?: submission.player
        SentRow(
            id = submission.id,
            game = game,
            detail = "$player · ${formatTime(Instant.ofEpochMilli(item.addedAt), zone)}",
            status = statusText(item.state, heldText(submission.app, catalog)),
            canDiscard = item.state is SentState.Failed || item.state == SentState.Lost,
            canResend = item.state == SentState.Lost,
        )
    }

/** A row for each outbox file Muninn can't read, which the owner can only discard. */
fun unreadableRows(ids: List<String>): List<SentRow> =
    ids.map { id ->
        SentRow(
            id = id,
            game = "A session Muninn can't read",
            detail = "Another version of Muninn saved it, or the file is damaged.",
            status = "Update Muninn to send it, or discard it.",
            canDiscard = true,
        )
    }

/** "Send now" shows while a session waits and nothing is being sent. */
fun canSendNow(state: SessionState): Boolean = !state.sending && state.sent.any { it.state is SentState.Waiting }
