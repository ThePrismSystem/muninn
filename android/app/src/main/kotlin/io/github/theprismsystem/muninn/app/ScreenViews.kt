package io.github.theprismsystem.muninn.app

import android.view.Display
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.DriverPanel
import io.github.theprismsystem.muninn.results.driverPanel
import io.github.theprismsystem.muninn.results.formatTime
import io.github.theprismsystem.muninn.results.formatUpdated
import io.github.theprismsystem.muninn.results.gpuName
import io.github.theprismsystem.muninn.results.groupLabel
import io.github.theprismsystem.muninn.results.playerView
import io.github.theprismsystem.muninn.results.plural
import java.time.ZoneId

/** Where the method and the published data live on the website. */
const val METHOD_URL = "https://muninn-thor.theprismsystem965.workers.dev/method/"
const val DATA_PAGE_URL = "https://muninn-thor.theprismsystem965.workers.dev/data/"

/** One choice card on the device screen: the models in a GPU group, their GPU and chip. */
data class DeviceChoice(
    val group: GpuGroup,
    val title: String,
    val detail: String?,
    val current: Boolean,
)

fun deviceChoices(
    catalog: Catalog?,
    current: GpuGroup,
): List<DeviceChoice> =
    GpuGroup.entries.map { group ->
        val chips =
            catalog
                ?.thorModels
                ?.filter { it.gpuGroup == group }
                ?.map { it.soc }
                ?.distinct()
                .orEmpty()
        DeviceChoice(
            group = group,
            title = catalog?.groupLabel(group) ?: group.id,
            detail = catalog?.let { (listOf(it.gpuName(group)) + chips).joinToString(" · ") },
            current = group == current,
        )
    }

/** The data screen's lines: when the results were built and checked, and what failed. */
data class DataView(
    val updated: String?,
    val checked: String,
    val failure: String?,
    /** "Check now" can help: live data, and a format this build reads. */
    val canCheck: Boolean,
    val canUseSample: Boolean,
)

private fun failureLine(failure: Failure): String =
    if (failure ==
        Failure.NEWER_FORMAT
    ) {
        "This data needs a newer version of Muninn."
    } else {
        "Couldn't check for new results."
    }

fun dataView(
    state: AppState,
    zone: ZoneId,
): DataView =
    when (val data = state.data) {
        DataState.Loading -> DataView(null, "Checking now", null, canCheck = false, canUseSample = state.canUseSample)
        is DataState.Failed ->
            DataView(
                updated = null,
                checked = "Not checked yet",
                failure = failureLine(data.failure),
                canCheck = data.failure != Failure.NEWER_FORMAT,
                canUseSample = state.canUseSample,
            )
        is DataState.Ready ->
            DataView(
                updated = "Results ${formatUpdated(data.data.dataset.generatedAt, zone)}",
                checked =
                    when {
                        data.sample -> "Showing the sample, not live results"
                        data.lastChecked == null -> "Not checked yet"
                        else -> "Last checked ${formatTime(data.lastChecked, zone)}"
                    },
                failure = data.failure?.let(::failureLine),
                canCheck = !data.sample && data.failure != Failure.NEWER_FORMAT,
                canUseSample = state.canUseSample,
            )
    }

/** The muted line beside a driver's name: its devices and labels, or "reference run" for stock. */
fun driverCaption(
    devices: Int,
    stock: Boolean,
    maintainerTested: Boolean,
    unverified: Boolean,
): String =
    if (stock) {
        "reference run"
    } else {
        listOfNotNull(
            plural(devices, "device"),
            "maintainer-tested".takeIf {
                maintainerTested
            },
            "unverified".takeIf { unverified },
        ).joinToString(" · ")
    }

/** Where a driver list takes focus: the driver the bottom screen shows, else the first row. */
fun focusStart(
    drivers: List<String>,
    focused: String?,
): String? = drivers.firstOrNull { it == focused } ?: drivers.firstOrNull()

/** The driver panel for the screen on top: the game list's driver, or the one it has focused. */
fun focusedPanel(
    state: AppState,
    zone: ZoneId,
): DriverPanel? {
    val data = state.results
    val result = state.topResult
    val driver = (state.top as? Screen.Games)?.driver ?: state.focusedDriver
    return if (data == null ||
        result == null ||
        driver == null
    ) {
        null
    } else {
        driverPanel(data, playerView(data, result, zone), driver)
    }
}

/** The line under the bottom screen's games: how many sit below the fold, and how to open one from here. */
fun gamesFooter(
    hidden: Int,
    state: AppState,
): String {
    val how =
        when {
            state.picking != null -> "press A to open the highlighted game"
            liveKeys(state).y == Action.StartPicking -> "touch a game or press Y to pick one"
            else -> "touch a game to open it"
        }
    return if (hidden == 0) how.replaceFirstChar { it.uppercase() } else "${plural(hidden, "more game")} · $how"
}

/** The game open on the top screen, which the bottom screen's list marks. */
fun openGame(state: AppState): String? = (state.top as? Screen.Game)?.game

/** Whether the results shown are cached ones a newer app would replace. */
fun needsUpdate(data: DataState): Boolean = data is DataState.Ready && data.failure == Failure.NEWER_FORMAT

/**
 * The display for the bottom screen: a presentation display, else any other. Never the app's
 * own, and never the built-in one, where a Presentation can't show.
 */
fun bottomDisplay(
    presentation: List<Int>,
    all: List<Int>,
    own: Int,
): Int? {
    val free = { display: Int -> display != own && display != Display.DEFAULT_DISPLAY }
    return presentation.firstOrNull(free) ?: all.firstOrNull(free)
}
