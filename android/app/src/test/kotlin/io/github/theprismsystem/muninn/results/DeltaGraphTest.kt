package io.github.theprismsystem.muninn.results

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Ported from site/src/lib/graph.test.ts. Coordinates are compared to a tenth of a unit.
class DeltaGraphTest {
    private val width = 600f
    private val height = 240f
    private val pad = GraphPadding(top = 10f, right = 12f, bottom = 26f, left = 52f)
    private val near = 0.1f

    private fun points(vararg percents: Double?): List<GraphPoint> =
        percents.mapIndexed { index, percent -> GraphPoint(number = index + 1, percent = percent, best = index == 0) }

    private fun graph(vararg percents: Double?): GraphLayout = deltaGraph(points(*percents), width, height, pad)

    private fun labels(vararg percents: Double?): List<String> = graph(*percents).gridlines.map { it.label }

    @Test
    fun putsZeroOnTheStockLineLabeledStock() {
        val layout = graph(0.14, 0.0, -0.03)
        assertEquals(layout.stockY, layout.gridlines.single { it.label == "stock" }.y, near)
        assertEquals(layout.stockY, layout.points[1].y, near)
    }

    @Test
    fun widensTheRangeToWhole10PercentStepsAlwaysIncludingZero() {
        assertEquals(listOf("+20%", "+10%", "stock", "−10%"), labels(0.14, -0.03))
        val ys = graph(0.14, -0.03).gridlines.map { it.y }
        assertEquals(ys.sorted(), ys)
        assertEquals(listOf("+10%", "stock"), labels(0.05))
    }

    @Test
    fun givesThePlotBoxInsideTheAxisLabels() {
        val plot = graph(0.1).plot
        assertTrue(plot.left > 0f && plot.right < width && plot.top >= 0f && plot.bottom < height)
        val layout = graph(0.1, -0.2)
        assertEquals(layout.plot.top, layout.gridlines.first().y, near)
        assertEquals(layout.plot.bottom, layout.gridlines.last().y, near)
        for (tick in layout.ticks) {
            assertTrue(tick.x > layout.plot.left && tick.x < layout.plot.right)
        }
    }

    @Test
    fun widensTheStepForABigLeadSoTheAxisKeepsAFewLabels() {
        assertEquals(listOf("+250%", "+200%", "+150%", "+100%", "+50%", "stock"), labels(2.5))
        assertEquals(listOf("+60%", "+40%", "+20%", "stock", "−20%", "−40%"), labels(0.45, -0.3))
    }

    @Test
    fun keepsTheCoarsestStepForALeadPastEveryStep() {
        val labels = labels(60.0)
        assertEquals("+6000%", labels.first())
        assertEquals(7, labels.size)
    }

    @Test
    fun spacesGamesEvenlyAndNumbersThem() {
        val layout = graph(0.1, 0.2, 0.05)
        assertEquals(listOf("1", "2", "3"), layout.ticks.map { it.label })
        val (a, b, c) = layout.ticks.map { it.x }
        assertEquals(b - a, c - b, near)
        assertEquals(listOf(a, b, c), layout.points.map { it.x })
    }

    @Test
    fun drawsAheadAboveTheStockLineAndBehindBelowIt() {
        val layout = graph(0.1, -0.05)
        assertEquals(listOf(Trend.AHEAD, Trend.BEHIND), layout.points.map { it.trend })
        assertTrue(layout.points[0].y < layout.stockY)
        assertTrue(layout.points[1].y > layout.stockY)
    }

    @Test
    fun skipsGamesWithoutANumberAndKeepsBest() {
        val layout = graph(0.1, null, 0.2)
        assertEquals(listOf(true, false), layout.points.map { it.best })
        assertEquals(3, layout.ticks.size)
    }

    @Test
    fun drawsNothingButTheFrameWhenNoGameHasANumber() {
        assertEquals(emptyList(), graph(null, null).points)
        assertEquals(listOf("+10%", "stock"), deltaGraph(emptyList(), width, height, pad).gridlines.map { it.label })
    }

    @Test
    fun thinsTheGameNumbersToTheRoomEachNeeds() {
        // 536 wide over 30 games is a 17.9 slot, so a 28 wide number shows every second game.
        val crowded = deltaGraph(points(*Array(30) { 0.01 }), width, height, pad)
        assertEquals(listOf("1", "3", "5"), visibleTicks(crowded, room = 28f).take(3).map { it.label })
        assertEquals(15, visibleTicks(crowded, room = 28f).size)
        assertEquals(listOf("1", "2", "3"), visibleTicks(graph(0.1, 0.2, 0.3), room = 28f).map { it.label })
    }

    @Test
    fun summarizesTheGraphForAScreenReader() {
        val mixed =
            listOf(
                GraphPoint(1, 0.1, best = true),
                GraphPoint(2, -0.02, best = false),
                GraphPoint(3, null, best = false),
                GraphPoint(4, 0.0, best = true),
            )
        assertEquals(
            "KIMCHI against stock: ahead in 2 of 3\u00A0games, behind in 1. Best driver in games 1 and 4.",
            graphSummary("KIMCHI", mixed),
        )
        assertEquals(
            "KIMCHI against stock: ahead in 1 of 1\u00A0game, behind in 0. Best driver in game 1.",
            graphSummary("KIMCHI", listOf(GraphPoint(1, 0.1, best = true))),
        )
        assertEquals(
            "KIMCHI against stock: ahead in 0 of 2\u00A0games, behind in 2.",
            graphSummary("KIMCHI", listOf(GraphPoint(1, -0.1, best = false), GraphPoint(2, -0.2, best = false))),
        )
        assertEquals(
            "KIMCHI against stock: ahead in 3 of 3\u00A0games, behind in 0. Best driver in games 1, 2 and 3.",
            graphSummary("KIMCHI", (1..3).map { GraphPoint(it, 0.1, best = true) }),
        )
    }
}
