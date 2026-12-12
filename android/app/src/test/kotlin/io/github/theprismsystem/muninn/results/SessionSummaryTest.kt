package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.RunScoreWeights
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.DriverRef
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.TypedRun
import io.github.theprismsystem.muninn.session.sampleCatalog
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SessionSummaryTest {
    private val catalog = sampleCatalog()
    private val weights = RunScoreWeights(0.5, 0.5)
    private val stock = StockDriver("V@0762.10")
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val purple = CustomDriver("purple-turnip", "T22")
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

    private fun run(
        driver: DriverRef,
        order: Int,
        average: Double,
        low: Double?,
        glitches: Glitches = Glitches.NONE,
    ) = TypedRun(driver, order, 33.8, 36.0, glitches, average, low)

    private fun summary(vararg runs: TypedRun) =
        sessionSummary(
            Session("id", info, runs.map { it.driver }, 33.8, runs.toList(), Step.Done),
            catalog,
            weights,
        )

    private val label = { ref: String -> catalog.driverName(ref).label }

    @Test
    fun scoresLikeTheNightlyJob() {
        assertEquals(0.7777, runScore(27.8, 20.1, 30.0, weights), 1e-4)
        assertEquals(27.8 / 30, runScore(27.8, null, 30.0, weights), 1e-9)
        assertEquals(1.0, runScore(70.0, 65.0, 60.0, weights), 1e-9)
        assertEquals(0.0, runScore(30.0, 0.0, 30.0, weights))
    }

    @Test
    fun comparesEachDriverWithStock() {
        val result =
            summary(
                run(k11, 0, 27.8, 20.1),
                run(purple, 1, 26.7, 18.8, Glitches.MINOR),
                run(stock, 2, 24.3, 17.1),
            )
        assertEquals(listOf("+16.2%", "+9.9%", "0.0%"), result.rows.map { it.delta?.text })
        assertEquals(
            listOf(label("k11mch1@v26.1.0"), label("purple-turnip@T22"), "Stock"),
            result.rows.map { it.label },
        )
        assertEquals(listOf("Fine", "Minor glitches", "Fine"), result.rows.map { it.looked })
        assertEquals(listOf("27.8", "26.7", "24.3"), result.rows.map { it.average })
        assertEquals("vs stock", result.reference)
        assertEquals(label("k11mch1@v26.1.0"), result.best)
        assertEquals("+16.2%", result.lead?.text)
        assertEquals(listOf(0, 1, 2), result.rows.map { it.index })
    }

    @Test
    fun comparesAveragesWhenAnyLowIsMissing() {
        val result = summary(run(k11, 0, 27.8, 20.1), run(purple, 1, 26.7, null), run(stock, 2, 24.3, 17.1))
        assertEquals(listOf("+14.4%", "+9.9%", "0.0%"), result.rows.map { it.delta?.text })
        assertEquals("n/a", result.rows[1].low)
    }

    @Test
    fun comparesWithTheSlowestWithoutStock() {
        val result = summary(run(purple, 0, 26.7, null), run(k11, 1, 27.8, null))
        assertEquals("vs slowest", result.reference)
        assertEquals(listOf("+4.1%", "0.0%"), result.rows.map { it.delta?.text })
    }

    @Test
    fun hasNoLeadWhenEveryRunCrashed() {
        val result = summary(run(k11, 0, 0.0, null, Glitches.CRASHED), run(purple, 1, 12.0, null, Glitches.MAJOR))
        assertEquals(listOf("Major glitches", "Crashed"), result.rows.map { it.looked })
        assertEquals(listOf("0.0%", null), result.rows.map { it.delta?.text })
        val crashed = summary(run(k11, 0, 0.0, null, Glitches.CRASHED), run(purple, 1, 0.0, null, Glitches.CRASHED))
        assertNull(crashed.best)
        assertNull(crashed.lead)
        assertEquals(listOf(null, null), crashed.rows.map { it.delta })
    }

    @Test
    fun putsACrashLastWithNoDelta() {
        val result =
            summary(run(stock, 0, 0.0, null, Glitches.CRASHED), run(k11, 1, 27.8, null), run(purple, 2, 26.7, null))
        assertEquals("Crashed", result.rows.last().looked)
        assertNull(result.rows.last().delta)
        assertEquals(0, result.rows.last().index)
        assertEquals("vs slowest", result.reference)
    }
}
