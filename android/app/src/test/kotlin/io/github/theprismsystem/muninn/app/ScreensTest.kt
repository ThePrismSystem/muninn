package io.github.theprismsystem.muninn.app

import android.view.Display
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.driverPanel
import io.github.theprismsystem.muninn.results.eden
import io.github.theprismsystem.muninn.results.playerView
import io.github.theprismsystem.muninn.results.sample
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals

private val CHECKED = Instant.parse("2026-12-11T09:00:00Z")

private fun appState(
    data: DataState,
    canUseSample: Boolean = true,
    stack: List<Screen> = listOf(Screen.Consoles(null), Screen.Data),
    focusedDriver: String? = null,
) = AppState(
    data = data,
    group = GpuGroup.ADRENO_740,
    stack = stack,
    focusedDriver = focusedDriver,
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
        assertEquals("6\u00A0devices", driverCaption(6, stock = false, maintainerTested = false, unverified = false))
        assertEquals(
            "1\u00A0device · maintainer-tested · unverified",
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

class BottomScreenTest {
    private val ready = DataState.Ready(sample, sample = true, lastChecked = null, failure = null)
    private val edenView = playerView(sample, eden, ZoneOffset.UTC)

    @Test
    fun showsTheDriverTheTopScreenHasFocused() {
        val player = Screen.Player("switch", "eden-duo")
        val game = Screen.Game("switch", "eden-duo", "witcher-3")
        for (top in listOf(player, game)) {
            assertEquals(
                driverPanel(sample, edenView, "stock"),
                focusedPanel(
                    appState(
                        ready,
                        stack = listOf(Screen.Consoles("switch"), player, top).distinct(),
                        focusedDriver = "stock",
                    ),
                    ZoneOffset.UTC,
                ),
            )
        }
    }

    @Test
    fun showsTheGameListsDriverAndNothingAwayFromAPlayer() {
        val list = Screen.Games("switch", "eden-duo", "stock")
        assertEquals(
            driverPanel(sample, edenView, "stock"),
            focusedPanel(appState(ready, stack = listOf(list)), ZoneOffset.UTC),
        )
        assertEquals(
            null,
            focusedPanel(appState(ready, stack = listOf(Screen.Player("switch", "eden-duo"))), ZoneOffset.UTC),
        )
        assertEquals(
            null,
            focusedPanel(
                appState(ready, stack = listOf(Screen.Consoles(null)), focusedDriver = "stock"),
                ZoneOffset.UTC,
            ),
        )
        assertEquals(null, focusedPanel(appState(DataState.Loading, stack = listOf(list)), ZoneOffset.UTC))
    }

    @Test
    fun saysHowToOpenAGameFromTheBottomScreensList() {
        val ready = DataState.Ready(sample, sample = true, lastChecked = null, failure = null)
        val eden = Screen.Player("switch", "eden-duo")
        val onPlayer = appState(ready, stack = listOf(Screen.Consoles("switch"), eden), focusedDriver = "stock")
        assertEquals("3\u00A0more games · touch a game or press Y to pick one", gamesFooter(3, onPlayer))
        assertEquals("Touch a game or press Y to pick one", gamesFooter(0, onPlayer))
        assertEquals(
            "1\u00A0more game · press A to open the highlighted game",
            gamesFooter(1, onPlayer.copy(picking = 2)),
        )
        val onGame = onPlayer.copy(stack = onPlayer.stack + Screen.Game("switch", "eden-duo", "xenoblade-chronicles-3"))
        assertEquals("Touch a game to open it", gamesFooter(0, onGame))
    }
}

class OpenGameTest {
    private val ready = DataState.Ready(sample, sample = true, lastChecked = null, failure = null)

    @Test
    fun namesTheGameOnTopForTheBottomScreensList() {
        val game = Screen.Game("switch", "eden-duo", "witcher-3")
        assertEquals("witcher-3", openGame(appState(ready, stack = listOf(Screen.Consoles("switch"), game))))
        assertEquals(null, openGame(appState(ready, stack = listOf(Screen.Player("switch", "eden-duo")))))
    }
}

class UpdateNoticeTest {
    @Test
    fun asksForAnUpdateWhenTheResultsShownAreOlderThanTheLatest() {
        val cached = DataState.Ready(sample, sample = false, lastChecked = null, failure = Failure.NEWER_FORMAT)
        assertEquals(true, needsUpdate(cached))
        assertEquals(false, needsUpdate(cached.copy(failure = Failure.UNREACHABLE)))
        assertEquals(false, needsUpdate(cached.copy(failure = null)))
        // With nothing cached the status screen already says so.
        assertEquals(false, needsUpdate(DataState.Failed(Failure.NEWER_FORMAT)))
    }
}

class BottomDisplayTest {
    @Test
    fun onlyAPublicPresentationDisplayCanHoldThePanel() {
        assertEquals(true, canHoldPresentation(Display.FLAG_PRESENTATION or Display.FLAG_SUPPORTS_PROTECTED_BUFFERS))
        assertEquals(false, canHoldPresentation(Display.FLAG_PRESENTATION or Display.FLAG_PRIVATE))
        assertEquals(false, canHoldPresentation(Display.FLAG_SECURE or Display.FLAG_SUPPORTS_PROTECTED_BUFFERS))
    }

    @Test
    fun picksAPresentationDisplayElseAnyOtherButNeverTheAppsOwn() {
        assertEquals(2, bottomDisplay(presentation = listOf(2), all = listOf(0, 2), own = 0))
        assertEquals(3, bottomDisplay(presentation = emptyList(), all = listOf(0, 3), own = 0))
        // The app moved to the bottom screen: a Presentation can't show on the built-in display, so
        // there's no panel.
        assertEquals(null, bottomDisplay(presentation = emptyList(), all = listOf(0, 2), own = 2))
        assertEquals(null, bottomDisplay(presentation = listOf(2), all = listOf(0, 2), own = 2))
        assertEquals(3, bottomDisplay(presentation = emptyList(), all = listOf(0, 2, 3), own = 2))
        assertEquals(null, bottomDisplay(presentation = emptyList(), all = listOf(0), own = 0))
    }
}
