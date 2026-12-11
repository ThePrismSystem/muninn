package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.sample
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals

private val CHECKED = Instant.parse("2026-12-11T09:00:00Z")

private fun appState(
    data: DataState,
    canUseSample: Boolean = true,
) = AppState(
    data = data,
    group = GpuGroup.ADRENO_740,
    stack = listOf(Screen.Consoles(null), Screen.Data),
    focusedDriver = null,
    picking = null,
    bottomScreen = false,
    useSample = false,
    canUseSample = canUseSample,
)

class DeviceChoicesTest {
    @Test
    fun namesEachGroupByItsModelsGpuAndChip() {
        assertEquals(
            listOf(
                DeviceChoice(
                    GpuGroup.ADRENO_740,
                    "Thor Base, Pro, Max",
                    "Adreno 740 · Snapdragon 8 Gen 2",
                    current = true,
                ),
                DeviceChoice(GpuGroup.ADRENO_650, "Thor Lite", "Adreno 650 · Snapdragon 865", current = false),
            ),
            deviceChoices(sample.catalog, GpuGroup.ADRENO_740),
        )
    }

    @Test
    fun fallsBackToTheGroupIdsWithoutACatalog() {
        assertEquals(
            listOf(
                DeviceChoice(GpuGroup.ADRENO_740, "adreno-740", null, current = false),
                DeviceChoice(GpuGroup.ADRENO_650, "adreno-650", null, current = true),
            ),
            deviceChoices(null, GpuGroup.ADRENO_650),
        )
    }
}

class DataViewTest {
    @Test
    fun saysWhenTheResultsWereBuiltAndLastChecked() {
        val ready = DataState.Ready(sample, sample = false, lastChecked = CHECKED, failure = null)
        assertEquals(
            DataView(
                updated = "Results updated 11 Dec 2026, 03:00",
                checked = "Last checked 11 Dec 2026, 09:00",
                failure = null,
                canCheck = true,
                canUseSample = true,
            ),
            dataView(appState(ready), ZoneOffset.UTC),
        )
    }

    @Test
    fun saysTheCheckFailedWhileKeepingTheResults() {
        val ready = DataState.Ready(sample, sample = false, lastChecked = null, failure = Failure.UNREACHABLE)
        val view = dataView(appState(ready, canUseSample = false), ZoneOffset.UTC)
        assertEquals("Not checked yet", view.checked)
        assertEquals("Couldn't check for new results.", view.failure)
        assertEquals(false, view.canUseSample)
    }

    @Test
    fun offersNoCheckForTheSampleOrANewerFormat() {
        val shown =
            dataView(
                appState(DataState.Ready(sample, sample = true, lastChecked = null, failure = null)),
                ZoneOffset.UTC,
            )
        assertEquals("Showing the sample, not live results", shown.checked)
        assertEquals(false, shown.canCheck)
        val newer = dataView(appState(DataState.Failed(Failure.NEWER_FORMAT)), ZoneOffset.UTC)
        assertEquals(
            DataView(null, "Not checked yet", "This data needs a newer version of Muninn.", false, true),
            newer,
        )
    }

    @Test
    fun saysItIsCheckingWhileItLoads() {
        assertEquals(
            DataView(null, "Checking now", null, false, true),
            dataView(appState(DataState.Loading), ZoneOffset.UTC),
        )
        assertEquals(
            "Couldn't check for new results.",
            dataView(appState(DataState.Failed(Failure.BAD_DATA)), ZoneOffset.UTC).failure,
        )
        assertEquals(true, dataView(appState(DataState.Failed(Failure.BAD_DATA)), ZoneOffset.UTC).canCheck)
    }
}

class DriverCaptionTest {
    @Test
    fun countsDevicesAndAddsTheLabelsThatApply() {
        assertEquals("6 devices", driverCaption(6, stock = false, maintainerTested = false, unverified = false))
        assertEquals(
            "1 device · maintainer-tested · unverified",
            driverCaption(1, stock = false, maintainerTested = true, unverified = true),
        )
        assertEquals("reference run", driverCaption(7, stock = true, maintainerTested = false, unverified = false))
    }
}

class FocusStartTest {
    @Test
    fun startsOnTheRememberedDriverElseTheFirstRow() {
        val drivers = listOf("kimchi", "purple", "stock", "gamehub")
        assertEquals("stock", focusStart(drivers, "stock"))
        assertEquals("kimchi", focusStart(drivers, "elsewhere"))
        assertEquals("kimchi", focusStart(drivers, null))
        assertEquals(null, focusStart(emptyList(), "stock"))
    }
}
