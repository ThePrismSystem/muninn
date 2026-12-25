package io.github.theprismsystem.muninn.session

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NumbersTest {
    @Test
    fun readsFpsWithEitherDecimalMark() {
        assertEquals(27.5, parseFps("27,5"))
        assertEquals(27.5, parseFps("27.5"))
        assertEquals(30.0, parseFps(" 30 "))
    }

    @Test
    fun refusesAnythingButAPlainNumber() {
        listOf("", "abc", "-1", "NaN", "Infinity", "1e2", "0x1p4", "30f", "1.", ".5").forEach {
            assertNull(parseFps(it), it)
        }
    }

    @Test
    fun namesEachProblemWithTheNumbers() {
        assertEquals(listOf(NumbersIssue.AverageMissing), numbersIssues("", "", Glitches.NONE))
        assertEquals(listOf(NumbersIssue.AverageTooHigh), numbersIssues("121", "", Glitches.NONE))
        assertEquals(listOf(NumbersIssue.ZeroNotCrashed), numbersIssues("0", "", Glitches.MINOR))
        assertEquals(listOf(NumbersIssue.AverageTooLow), numbersIssues("0.5", "", Glitches.CRASHED))
        assertEquals(emptyList(), numbersIssues("1", "", Glitches.NONE))
        assertEquals(emptyList(), numbersIssues("0", "", Glitches.CRASHED))
        assertEquals(listOf(NumbersIssue.LowAboveAverage), numbersIssues("30", "31", Glitches.NONE))
        assertEquals(listOf(NumbersIssue.LowInvalid), numbersIssues("30", "x", Glitches.NONE))
        assertEquals(listOf(NumbersIssue.PickGlitches), numbersIssues("30", "", null))
    }

    @Test
    fun takesTheLowAsOptional() {
        assertEquals(emptyList(), numbersIssues("27.8", "", Glitches.NONE))
        assertEquals(emptyList(), numbersIssues("120", "120", Glitches.NONE))
    }
}
