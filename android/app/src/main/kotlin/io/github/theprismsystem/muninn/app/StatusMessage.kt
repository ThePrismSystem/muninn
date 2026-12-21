package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup

/** Where Muninn's releases are published, for a data format this build can't read. */
const val RELEASES_URL = "https://github.com/ThePrismSystem/muninn/releases"

/** The form that asks for a player the catalog lacks. */
const val REQUESTS_URL = "https://github.com/ThePrismSystem/muninn/issues/new?template=player_request.yml"

/** The README's list of what a session sends and what's published. */
const val PRIVACY_URL = "https://github.com/ThePrismSystem/muninn#what-muninn-sends"

enum class StatusAction { RETRY, UPDATE }

/** What the results screens say instead of results, and what they offer. */
data class StatusMessage(
    val title: String,
    val sentence: String,
    val action: StatusAction?,
)

private val LOADING = StatusMessage("Loading results", "The first time takes a few seconds.", null)

private val EMPTY =
    StatusMessage("No results yet", "The first ones appear the night after someone records a session.", null)

private fun failed(failure: Failure): StatusMessage =
    when (failure) {
        Failure.UNREACHABLE ->
            StatusMessage(
                "Couldn't reach the results",
                "Muninn downloads them once, then works offline. Check the connection and try again.",
                StatusAction.RETRY,
            )
        Failure.BAD_DATA ->
            StatusMessage(
                "The download didn't finish",
                "The results came through damaged or cut off. Trying again usually fixes it.",
                StatusAction.RETRY,
            )
        Failure.NEWER_FORMAT ->
            StatusMessage(
                "This data needs a newer version of Muninn",
                "Update the app to read the latest results.",
                StatusAction.UPDATE,
            )
    }

/** The message for the data state, or null when the group has results to show. */
fun statusMessage(
    data: DataState,
    group: GpuGroup,
): StatusMessage? =
    when (data) {
        DataState.Loading -> LOADING
        is DataState.Failed -> failed(data.failure)
        is DataState.Ready ->
            EMPTY.takeIf {
                data.data.dataset.results
                    .none { it.gpuGroup == group }
            }
    }
