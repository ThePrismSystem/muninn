package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.driverName
import io.github.theprismsystem.muninn.results.formatNumber
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.NumbersIssue
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.coolTarget
import io.github.theprismsystem.muninn.session.driverId

/** Why Start is off, as one sentence beside it. */
fun setupIssueText(issue: SetupIssue): String =
    when (issue) {
        SetupIssue.NoCatalog -> "Muninn needs the driver catalog first. Check the connection, then try again."
        SetupIssue.NotAThor -> "Muninn records sessions on an AYN Thor, and this device isn't one."
        SetupIssue.CaptureNotReady -> "Record needs Shizuku and the overlay permission first."
        SetupIssue.PickPlayer -> "Choose the player."
        SetupIssue.PickGame -> "Choose the game."
        SetupIssue.OpenGl -> "Custom drivers only change Vulkan. Switch the player to Vulkan to compare drivers."
        is SetupIssue.NotInstalled -> "Install ${issue.playerName} on this Thor first."
        SetupIssue.TwoDrivers -> "Choose at least two different drivers."
        SetupIssue.TooManyDrivers -> "A session compares at most 12 drivers."
        SetupIssue.PickTarget -> "Choose the target frame rate."
        SetupIssue.TargetRange -> "The target must be above 0 and at most 120."
        SetupIssue.PickPerformance -> "Choose the performance mode."
        SetupIssue.PickFan -> "Choose the fan setting."
    }

/** What's wrong with a run's typed numbers, as a sentence under the fields. */
fun numbersIssueText(issue: NumbersIssue): String =
    when (issue) {
        NumbersIssue.AverageMissing -> "Type the average FPS as a number, such as 27.8."
        NumbersIssue.AverageTooHigh -> "The average can't be above 120, the screen's top refresh rate."
        NumbersIssue.ZeroNotCrashed -> "An average of 0 means the game didn't run, so mark the run as crashed."
        NumbersIssue.AverageTooLow ->
            "An average under 1 FPS means the game didn't really run. Type 0 and mark the run as crashed."
        NumbersIssue.LowAboveAverage -> "The 1% low can't be above the average."
        NumbersIssue.LowInvalid -> "Type the 1% low as a number, or leave it empty."
        NumbersIssue.PickGlitches -> "Say how the run looked."
    }

data class GlitchChoice(
    val answer: Glitches,
    val title: String,
    val detail: String,
)

/** The one question after each run. */
val GLITCH_CHOICES =
    listOf(
        GlitchChoice(Glitches.NONE, "No problems", "It looked the way it should"),
        GlitchChoice(Glitches.MINOR, "Minor glitches", "A flicker or a missing effect"),
        GlitchChoice(Glitches.MAJOR, "Major glitches", "Broken textures, wrong colors or missing models"),
        GlitchChoice(Glitches.CRASHED, "Crashed", "The game closed or froze"),
    )

/** The run the session is on: the one being switched to, played or changed. */
fun Session.currentIndex(): Int =
    when (val at = step) {
        is Step.Switch -> at.index
        is Step.Playing -> at.index
        is Step.Edit -> at.index
        is Step.Captured -> at.index
        Step.Done -> runs.size
    }

fun Session.driverLabel(
    index: Int,
    catalog: Catalog,
): String = order.getOrNull(index)?.let { catalog.driverName(driverId(it)).label }.orEmpty()

fun driverCount(session: Session): String = "Driver ${session.currentIndex() + 1} of ${session.order.size}"

fun switchHeading(
    session: Session,
    catalog: Catalog,
): String {
    val player = catalog.playerOf(session.info.player).name
    val index = session.currentIndex()
    if ((session.step as? Step.Switch)?.again == true) return "Record ${session.driverLabel(index, catalog)} again"
    val stock = session.order.getOrNull(index) is StockDriver
    val driver = if (stock) "the stock driver" else session.driverLabel(index, catalog)
    return "Switch $player to $driver"
}

fun coolingText(session: Session): String =
    "Waiting for ${formatNumber(session.coolTarget(), 1)} °C, one degree above where the session started."
