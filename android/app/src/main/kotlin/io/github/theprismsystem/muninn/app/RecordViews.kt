package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.formatNumber
import io.github.theprismsystem.muninn.results.gameTitle
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.DriverChoice
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Run
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.driverChoices
import io.github.theprismsystem.muninn.session.numbers

private const val FPS_DIGITS = 1

/** Where a driver stands in the session: measured, crashed, the one up now, or still to come. */
enum class RunState { DONE, CRASHED, NOW, LATER }

/** One driver in the session's run order: what it measured, or where it stands. */
data class RunLine(
    val label: String,
    val detail: String,
    val state: RunState,
)

private fun measured(
    run: Run,
    targetFps: Double,
): String {
    val numbers = run.numbers(targetFps)
    val average = "${formatNumber(numbers?.averageFps, FPS_DIGITS)} fps"
    return when {
        run.glitches == Glitches.CRASHED -> "Crashed"
        numbers?.onePercentLowFps == null -> average
        else -> "$average · low ${formatNumber(numbers.onePercentLowFps, FPS_DIGITS)}"
    }
}

private fun Run.state(): RunState = if (glitches == Glitches.CRASHED) RunState.CRASHED else RunState.DONE

/** Every driver in run order: finished ones with their numbers, the current one marked. */
fun runLines(
    session: Session,
    catalog: Catalog,
): List<RunLine> {
    val current = session.currentIndex()
    val now = if (session.step is Step.Switch) "next" else "now"
    return session.order.indices.map { index ->
        val run = session.runs.getOrNull(index)
        val label = session.driverLabel(index, catalog)
        when {
            index == current && session.step != Step.Done -> RunLine(label, now, RunState.NOW)
            run != null -> RunLine(label, measured(run, session.info.targetFps), run.state())
            else -> RunLine(label, "after that", RunState.LATER)
        }
    }
}

/** How to switch the player to the next driver, as the catalog writes them for the player. */
fun switchSteps(
    session: Session,
    catalog: Catalog,
): List<String> =
    catalog.players
        .find { it.id == session.info.player }
        ?.customDrivers
        ?.steps
        .orEmpty()

/** The steps pick a custom driver; for stock the owner picks the system driver instead. */
fun stockNote(session: Session): String? =
    "For stock, choose the system driver where the steps pick one.".takeIf {
        session.order.getOrNull(session.currentIndex()) is StockDriver
    }

fun stepsNote(
    session: Session,
    catalog: Catalog,
): String {
    if (session.info.app != null) return "Muninn doesn't know this app's menus, so these steps are general."
    val name = catalog.playerOf(session.info.player).name
    val version =
        catalog.players
            .find { it.id == session.info.player }
            ?.customDrivers
            ?.writtenFor
    return if (version == null) "Steps for $name." else "Steps for $name $version."
}

/** A typed number as the owner would write it: 27.8, 30, 29.97. */
fun plainNumber(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()

/** "Tears of the Kingdom · Eden Duo · target 30 fps" over the finished session. */
fun doneContext(
    session: Session,
    catalog: Catalog,
): String {
    val game = catalog.gameTitle(session.info.console, session.info.game)
    val player = catalog.playerOf(session.info.player).name
    return "$game · $player · target ${plainNumber(session.info.targetFps)} fps"
}

data class DriverGroup(
    val name: String,
    val choices: List<DriverChoice>,
)

/** The custom drivers built for this GPU, by source, each newest first. Sources with none are left out. */
fun driverGroups(
    catalog: Catalog,
    group: GpuGroup,
): List<DriverGroup> {
    val custom =
        driverChoices(catalog, group).mapNotNull { choice ->
            (choice.ref as? CustomDriver)?.let { it.source to choice }
        }
    val bySource = custom.groupBy({ it.first }, { it.second })
    return catalog.driverSources.mapNotNull { source -> bySource[source.id]?.let { DriverGroup(source.name, it) } }
}
