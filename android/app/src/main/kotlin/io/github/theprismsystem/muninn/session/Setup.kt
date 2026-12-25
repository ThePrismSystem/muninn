package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.ConsoleEntry
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerEntry
import io.github.theprismsystem.muninn.data.ThorModel
import io.github.theprismsystem.muninn.data.family
import io.github.theprismsystem.muninn.results.driverName
import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.random.Random

/** The panel's top refresh rate; no target can be faster. */
const val MAX_TARGET_FPS = 120.0
private const val MINUTES_PER_RUN = 3

/** The Thor's performance modes and fan settings as its AYN menu names them. */
val PERFORMANCE_MODES = listOf("Standard", "Performance", "High performance")
val FAN_SETTINGS = listOf("Quiet", "Smart", "Sport", "Custom")

/** The stock driver before Start reads its version. */
val UNREAD_STOCK = StockDriver("")

enum class Renderer { VULKAN, OPENGL }

/** What the owner has chosen so far on the setup screen. */
@Serializable
data class Setup(
    val console: String? = null,
    val player: String? = null,
    /** The app to record when the catalog lacks it; [player] is then "other". */
    val app: RequestedApp? = null,
    val game: String? = null,
    val renderer: Renderer = Renderer.VULKAN,
    val drivers: List<DriverRef> = listOf(UNREAD_STOCK),
    val targetFps: Double? = null,
    val performanceMode: String? = null,
    val fanSetting: String? = null,
)

/** Why Start is off, in the order the setup screen names them. */
sealed interface SetupIssue {
    data object NoCatalog : SetupIssue

    data object NotAThor : SetupIssue

    /** A recorded session needs Shizuku and the overlay permission. */
    data object CaptureNotReady : SetupIssue

    data object PickPlayer : SetupIssue

    data object PickGame : SetupIssue

    data object OpenGl : SetupIssue

    data class NotInstalled(
        val player: String,
    ) : SetupIssue

    data object TwoDrivers : SetupIssue

    data object TooManyDrivers : SetupIssue

    data object PickTarget : SetupIssue

    data object TargetRange : SetupIssue

    data object PickPerformance : SetupIssue

    data object PickFan : SetupIssue
}

/** The catalog's players a session can compare drivers in: Vulkan, and able to load custom drivers. */
fun recordablePlayers(catalog: Catalog): List<PlayerEntry> =
    catalog.players.filter { it.id != OTHER_PLAYER && "vulkan" in it.renderers && it.customDrivers != null }

/** A player under one of its consoles, as the setup's player row shows it. */
data class PlayerChoice(
    val console: ConsoleEntry,
    val player: PlayerEntry,
)

/** Each recordable player once for every console it runs, consoles in catalog order. */
fun playerChoices(catalog: Catalog): List<PlayerChoice> {
    val players = recordablePlayers(catalog)
    return catalog.consoles.flatMap { console ->
        players.filter { console.id in it.consoles }.map { PlayerChoice(console, it) }
    }
}

data class DriverChoice(
    val ref: DriverRef,
    val label: String,
)

/** Stock, then every release built for this group's GPU, each source newest first. */
fun driverChoices(
    catalog: Catalog,
    group: GpuGroup,
): List<DriverChoice> {
    val custom =
        catalog.driverSources
            .filter { group.family in it.gpuFamilies }
            .flatMap { source ->
                catalog.releases[source.id]
                    .orEmpty()
                    .sortedByDescending { Instant.parse(it.publishedAt) }
                    .map { CustomDriver(source.id, it.tag) }
            }
    return (listOf(UNREAD_STOCK) + custom).map { DriverChoice(it, catalog.driverName(driverId(it)).label) }
}

private fun choiceIssues(
    setup: Setup,
    catalog: Catalog,
    installedVersion: String?,
): List<SetupIssue> {
    val player = catalog.players.find { it.id == setup.player && setup.console in it.consoles }
    val game = catalog.games.find { it.id == setup.game && it.console == setup.console }
    return listOfNotNull(
        SetupIssue.PickPlayer.takeIf { player == null },
        SetupIssue.PickGame.takeIf { player != null && game == null },
        SetupIssue.OpenGl.takeIf { setup.renderer == Renderer.OPENGL },
        player?.takeIf { installedVersion == null }?.let { SetupIssue.NotInstalled(it.name) },
    )
}

private fun driverIssues(drivers: List<DriverRef>): List<SetupIssue> =
    listOfNotNull(
        SetupIssue.TwoDrivers.takeIf { drivers.map(::driverId).toSet().size < 2 },
        SetupIssue.TooManyDrivers.takeIf { drivers.size > MAX_RUNS },
    )

private fun settingIssues(setup: Setup): List<SetupIssue> {
    val target = setup.targetFps
    return listOfNotNull(
        SetupIssue.PickTarget.takeIf { target == null },
        SetupIssue.TargetRange.takeIf { target != null && (target <= 0 || target > MAX_TARGET_FPS) },
        SetupIssue.PickPerformance.takeIf { setup.performanceMode == null },
        SetupIssue.PickFan.takeIf { setup.fanSetting == null },
    )
}

/** Everything that keeps Start off; Start is on only when this is empty. */
fun setupIssues(
    setup: Setup,
    catalog: Catalog?,
    model: ThorModel?,
    installedVersion: String?,
): List<SetupIssue> =
    if (catalog == null) {
        listOf(SetupIssue.NoCatalog)
    } else {
        listOfNotNull(SetupIssue.NotAThor.takeIf { model == null }) +
            choiceIssues(setup, catalog, installedVersion) +
            driverIssues(setup.drivers) +
            settingIssues(setup)
    }

/** Shuffled, so no driver always goes first. */
fun runOrder(
    drivers: List<DriverRef>,
    random: Random,
): List<DriverRef> = drivers.shuffled(random)

fun estimateMinutes(runs: Int): Int = runs * MINUTES_PER_RUN
