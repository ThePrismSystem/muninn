package io.github.theprismsystem.muninn.results

import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.assertEquals

// Ported from site/src/lib/format.test.ts, so both surfaces format the same numbers alike.
class FormatTest {
    @Test
    fun signsALeadAndMarksItAhead() {
        assertEquals(Delta("+14.2%", Trend.AHEAD), formatDelta(0.142, 1))
        assertEquals(Delta("+18%", Trend.AHEAD), formatDelta(0.18, 0))
    }

    @Test
    fun usesATrueMinusForADeficit() {
        assertEquals(Delta("−1.8%", Trend.BEHIND), formatDelta(-0.018, 1))
    }

    @Test
    fun showsAnythingThatRoundsToZeroAsEvenWithoutASign() {
        assertEquals(Delta("0.0%", Trend.EVEN), formatDelta(0.0004, 1))
        assertEquals(Delta("0.0%", Trend.EVEN), formatDelta(-0.0004, 1))
        assertEquals(Delta("0%", Trend.EVEN), formatDelta(0.004, 0))
    }

    @Test
    fun roundsAMeasuredNumberAndSaysNaForNone() {
        assertEquals("58.2", formatNumber(58.24, 1))
        assertEquals("n/a", formatNumber(null, 1))
    }

    @Test
    fun roundsLikeJavaScriptsToFixed() {
        // 0.15 is a little under 0.15 in binary, so toFixed rounds it down; String.format
        // would round it up.
        assertEquals("0.1", formatNumber(0.15, 1))
        assertEquals("0.3", formatNumber(0.25, 1))
    }

    @Test
    fun ignoresTheDeviceLocale() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            assertEquals(Delta("+14.2%", Trend.AHEAD), formatDelta(0.142, 1))
            assertEquals("58.2", formatNumber(58.24, 1))
            assertEquals("updated 11 Dec 2026, 03:07", formatUpdated("2026-12-11T03:07:00.000Z", ZoneOffset.UTC))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun givesTheDateAndTimeOfTheBuildInTheDevicesZone() {
        assertEquals("updated 11 Dec 2026, 03:07", formatUpdated("2026-12-11T03:07:00.000Z", ZoneOffset.UTC))
        assertEquals(
            "updated 11 Dec 2026, 04:07",
            formatUpdated("2026-12-11T03:07:00.000Z", ZoneId.of("Europe/Berlin")),
        )
        assertEquals("updated 2 Jan 2027, 23:59", formatUpdated("2027-01-02T23:59:00.000Z", ZoneOffset.UTC))
    }

    @Test
    fun countsWordsAndFractionsTheWayTheCopyReads() {
        assertEquals("1\u00A0device", plural(1, "device"))
        assertEquals("7\u00A0devices", plural(7, "device"))
        assertEquals("2\u00A0more devices", plural(2, "more device"))
        assertEquals("3%", percentText(0.03))
    }

    @Test
    fun keepsACountOnTheSameLineAsItsNoun() {
        assertEquals("6\u00A0devices", plural(6, "device"))
        assertEquals("1\u00A0game", plural(1, "game"))
    }
}
