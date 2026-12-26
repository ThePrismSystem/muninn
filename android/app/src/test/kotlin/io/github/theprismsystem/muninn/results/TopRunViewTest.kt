package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.RunEntry
import io.github.theprismsystem.muninn.data.TopRun
import io.github.theprismsystem.muninn.data.TopRunGlitches
import io.github.theprismsystem.muninn.data.Tuning
import org.junit.Test
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val run: TopRun =
    checkNotNull(
        sample.dataset.results
            .first { it.player == "asterwake" }
            .games
            .first { it.game == "tears-of-the-kingdom" }
            .topRun,
    )

private fun view(change: (TopRun) -> TopRun = { it }) = topRunView(sample, change(run), UTC)

class TopRunViewTest {
    @Test
    fun showsTheRunAndTheSettingsItsSessionUsed() {
        val view = view()
        assertEquals("fps with Mr. Purple Turnip T22", view.unitAndDriver)
        assertEquals("MrPurple666/purple-turnip", view.source?.repository)
        assertEquals("37.2", view.averageFps)
        assertEquals("30.4", view.onePercentLowFps)
        assertEquals("0.0", view.stuttersPerMinute)
        assertEquals(
            listOf(
                Fact("Thor", "Thor Max"),
                Fact("Performance mode", "High performance"),
                Fact("Fan", "Custom · 80%"),
                Fact("Clocks", "Medium Underclock"),
                Fact("CPU caps", "1.79, 2.80, 2.59\u00A0GHz"),
                Fact("GPU cap", "550\u00A0MHz"),
                Fact("Player version", "1.0.13"),
                Fact("Target", "60\u00A0fps"),
            ),
            view.facts,
        )
        assertEquals("Recorded 10 Dec 2026", view.origin)
        assertEquals(false, view.minorGlitches)
    }

    @Test
    fun leavesOutSettingsNobodyKnows() {
        val view =
            view {
                it.copy(
                    playerVersion = null,
                    performanceMode = null,
                    fanSetting = null,
                    fanSpeedPercent = null,
                    tuning = null,
                    onePercentLowFps = null,
                    stuttersPerMinute = null,
                )
            }
        assertEquals(listOf("Thor", "Target"), view.facts.map { it.label })
        assertEquals("n/a", view.onePercentLowFps)
        assertEquals("n/a", view.stuttersPerMinute)
    }

    @Test
    fun namesOnlyTheClocksItKnows() {
        fun clocks(tuning: Tuning) =
            view { it.copy(tuning = tuning) }.facts.filter { it.label in setOf("Clocks", "CPU caps", "GPU cap") }
        assertEquals(
            listOf(Fact("CPU caps", "1.79, unread\u00A0GHz")),
            clocks(Tuning(null, listOf(1_785_600, null), null)),
        )
        assertEquals(
            listOf(Fact("Clocks", "Stock"), Fact("CPU caps", "2.02\u00A0GHz")),
            clocks(Tuning("Stock", listOf(2_016_000), null)),
        )
    }

    @Test
    fun marksATypedRunUnverified() {
        assertEquals("Typed in 10 Dec 2026 · unverified", view { it.copy(entry = RunEntry.TYPED) }.origin)
    }

    @Test
    fun datesTheRunInTheDevicesZone() {
        assertEquals("Recorded 11 Dec 2026", topRunView(sample, run, ZoneOffset.ofHours(9)).origin)
    }

    @Test
    fun saysWhenTheRunHadMinorGlitches() {
        assertTrue(view { it.copy(glitches = TopRunGlitches.MINOR) }.minorGlitches)
    }

    @Test
    fun namesStockAndAThorTheCatalogLacks() {
        val view = view { it.copy(driver = "stock", thorModel = "thor-next", targetFps = 59.94) }
        assertEquals("fps with the stock driver", view.unitAndDriver)
        assertNull(view.source)
        assertEquals("thor-next", view.facts.first().value)
        assertEquals("59.94\u00A0fps", view.facts.last().value)
    }
}
