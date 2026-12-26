package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.NumbersIssue
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.sampleCatalog
import org.junit.Test
import kotlin.test.assertEquals

class RecordCopyTest {
    private val catalog = sampleCatalog()
    private val info =
        SessionInfo(
            "switch",
            "eden-duo",
            "tears-of-the-kingdom",
            30.0,
            "Standard",
            "Smart",
            "thor-pro",
            "Adreno 740",
            "b",
            "1",
        )
    private val order =
        listOf(CustomDriver("purple-turnip", "T22"), StockDriver("V@0762.10"), CustomDriver("k11mch1", "v26.1.0"))
    private val session = Session("id", info, order, 33.8, emptyList(), Step.Switch(1))

    @Test
    fun saysWhatEachSetupIssueNeeds() {
        assertEquals("Install Eden Duo on this Thor first.", setupIssueText(SetupIssue.NotInstalled("Eden Duo")))
        assertEquals(
            "Muninn records sessions on an AYN Thor, and this device isn't one.",
            setupIssueText(SetupIssue.NotAThor),
        )
        assertEquals("Choose at least two different drivers.", setupIssueText(SetupIssue.TwoDrivers))
        assertEquals("A session compares at most 12 drivers.", setupIssueText(SetupIssue.TooManyDrivers))
        assertEquals("The target must be above 0 and at most 120.", setupIssueText(SetupIssue.TargetRange))
        listOf(
            SetupIssue.NoCatalog,
            SetupIssue.PickPlayer,
            SetupIssue.PickGame,
            SetupIssue.OpenGl,
            SetupIssue.PickTarget,
            SetupIssue.PickPerformance,
            SetupIssue.PickFan,
        ).forEach { assertEquals(true, setupIssueText(it).endsWith("."), it.toString()) }
    }

    @Test
    fun saysWhatEachNumbersIssueNeeds() {
        assertEquals("Type the average FPS as a number, such as 27.8.", numbersIssueText(NumbersIssue.AverageMissing))
        assertEquals("The 1% low can't be above the average.", numbersIssueText(NumbersIssue.LowAboveAverage))
        assertEquals(
            "An average of 0 means the game didn't run, so mark the run as crashed.",
            numbersIssueText(NumbersIssue.ZeroNotCrashed),
        )
        assertEquals(
            "An average under 1 FPS means the game didn't really run. Type 0 and mark the run as crashed.",
            numbersIssueText(NumbersIssue.AverageTooLow),
        )
        listOf(NumbersIssue.AverageTooHigh, NumbersIssue.LowInvalid, NumbersIssue.PickGlitches)
            .forEach { assertEquals(true, numbersIssueText(it).endsWith("."), it.toString()) }
    }

    @Test
    fun namesTheGlitchAnswersAsTheComp() {
        assertEquals(
            listOf("No problems", "Minor glitches", "Major glitches", "Crashed"),
            GLITCH_CHOICES.map { it.title },
        )
        assertEquals(
            listOf(Glitches.NONE, Glitches.MINOR, Glitches.MAJOR, Glitches.CRASHED),
            GLITCH_CHOICES.map { it.answer },
        )
        assertEquals("Broken textures, wrong colors or missing models", GLITCH_CHOICES[2].detail)
    }

    @Test
    fun saysWhereTheSessionIsAndWhatItWaitsFor() {
        assertEquals("Driver 2 of 3", driverCount(session))
        assertEquals("Waiting for 34.8 °C, one degree above where the session started.", coolingText(session))
        assertEquals("Switch Eden Duo to the stock driver", switchHeading(session, catalog))
        assertEquals(
            "Switch Eden Duo to Mr. Purple Turnip T22",
            switchHeading(session.copy(step = Step.Switch(0)), catalog),
        )
    }
}
