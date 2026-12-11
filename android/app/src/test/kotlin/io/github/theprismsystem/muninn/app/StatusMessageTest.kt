package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.sample
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatusMessageTest {
    private val empty = sample.copy(dataset = sample.dataset.copy(results = emptyList()))

    @Test
    fun saysItIsLoadingWithoutOfferingAnything() {
        assertEquals(
            StatusMessage("Loading results", "The first time takes a few seconds.", null),
            statusMessage(DataState.Loading, GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun offersARetryWhenTheServerCantBeReached() {
        assertEquals(
            StatusMessage(
                "Couldn't reach the results",
                "Muninn downloads them once, then works offline. Check the connection and try again.",
                StatusAction.RETRY,
            ),
            statusMessage(DataState.Failed(Failure.UNREACHABLE), GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun offersARetryWhenTheDownloadBroke() {
        assertEquals(
            StatusMessage(
                "The download didn't finish",
                "The results came through damaged or cut off. Trying again usually fixes it.",
                StatusAction.RETRY,
            ),
            statusMessage(DataState.Failed(Failure.BAD_DATA), GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun pointsToTheUpdateForANewerFormat() {
        assertEquals(
            StatusMessage(
                "This data needs a newer version of Muninn",
                "Update the app to read the latest results.",
                StatusAction.UPDATE,
            ),
            statusMessage(DataState.Failed(Failure.NEWER_FORMAT), GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun saysWhenAGroupHasNoResultsYet() {
        val ready = DataState.Ready(empty, sample = false, lastChecked = null, failure = null)
        assertEquals(
            StatusMessage("No results yet", "The first ones appear the night after someone records a session.", null),
            statusMessage(ready, GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun saysNothingWhenThereAreResults() {
        assertNull(
            statusMessage(
                DataState.Ready(sample, sample = true, lastChecked = null, failure = null),
                GpuGroup.ADRENO_650,
            ),
        )
    }
}
