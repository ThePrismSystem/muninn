package io.github.theprismsystem.muninn.results

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Ported from site/src/lib/graph.ts. The app draws the line and area from the points.

/** One game on a driver's delta graph: its lead over stock, or null when not measured. */
data class GraphPoint(
    val number: Int,
    val percent: Double?,
    val best: Boolean,
)

/** Room for the axis labels around the plot. */
data class GraphPadding(
    val top: Float,
    val right: Float,
    val bottom: Float,
    val left: Float,
)

data class PlotBox(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
)

data class Gridline(
    val y: Float,
    val label: String,
)

data class Tick(
    val x: Float,
    val label: String,
)

data class PlottedPoint(
    val x: Float,
    val y: Float,
    val trend: Trend,
    val best: Boolean,
)

data class GraphLayout(
    val width: Float,
    val height: Float,
    val stockY: Float,
    /** The plotting area inside the axis labels. */
    val plot: PlotBox,
    val gridlines: List<Gridline>,
    val ticks: List<Tick>,
    val points: List<PlottedPoint>,
)

// Steps between gridlines, as fractions of stock: the finest that keeps the axis to a few lines.
private const val STEP_TENTH = 0.1
private const val STEP_FIFTH = 0.2
private const val STEP_HALF = 0.5
private const val STEP_ONE = 1.0
private const val STEP_TWO = 2.0
private const val STEP_FIVE = 5.0
private const val STEP_TEN = 10.0
private val STEPS = listOf(STEP_TENTH, STEP_FIFTH, STEP_HALF, STEP_ONE, STEP_TWO, STEP_FIVE, STEP_TEN)
private const val MAX_INTERVALS = 5
private const val PERCENT = 100
private const val EPSILON = 1e-9

/** Each game sits in the middle of its slot along the x axis. */
private const val SLOT_CENTER = 0.5

private data class Axis(
    val step: Double,
    val top: Int,
    val bottom: Int,
)

private fun gridLabel(value: Double): String {
    val percent = (abs(value) * PERCENT).roundToLong()
    return when {
        value == 0.0 -> "stock"
        value > 0 -> "+$percent%"
        else -> "−$percent%"
    }
}

/** The whole steps above and below stock that hold every value, at the finest step that fits. */
private fun axis(values: List<Double>): Axis {
    val most = max(0.0, values.maxOrNull() ?: 0.0)
    val least = min(0.0, values.minOrNull() ?: 0.0)

    fun span(step: Double) =
        Axis(
            step = step,
            top = max(0, ceil(most / step - EPSILON).toInt()),
            bottom = min(0, floor(least / step + EPSILON).toInt()),
        )
    return STEPS.map(::span).firstOrNull { it.top - it.bottom <= MAX_INTERVALS } ?: span(STEPS.last())
}

/** Lays out one driver's lead over stock, game by game, in a width by height box. */
fun deltaGraph(
    points: List<GraphPoint>,
    width: Float,
    height: Float,
    pad: GraphPadding,
): GraphLayout {
    val (step, top, bottom) = axis(points.mapNotNull { it.percent })
    val high = if (top == bottom) bottom + 1 else top
    val plotWidth = width - pad.left - pad.right
    val plotHeight = height - pad.top - pad.bottom

    fun y(percent: Double): Float =
        (pad.top + ((high * step - percent) / ((high - bottom) * step)) * plotHeight).toFloat()

    fun x(index: Int): Float = pad.left + ((index + SLOT_CENTER) * plotWidth / max(points.size, 1)).toFloat()

    return GraphLayout(
        width = width,
        height = height,
        stockY = y(0.0),
        plot = PlotBox(left = pad.left, right = width - pad.right, top = pad.top, bottom = height - pad.bottom),
        gridlines = (high downTo bottom).map { line -> Gridline(y(line * step), gridLabel(line * step)) },
        ticks = points.mapIndexed { index, point -> Tick(x(index), point.number.toString()) },
        points =
            points.mapIndexedNotNull { index, point ->
                point.percent?.let { percent ->
                    PlottedPoint(x(index), y(percent), if (percent < 0) Trend.BEHIND else Trend.AHEAD, point.best)
                }
            },
    )
}

/** The game numbers that fit under the graph: every nth, so each has [room] to itself. */
fun visibleTicks(
    layout: GraphLayout,
    room: Float,
): List<Tick> {
    val spacing = (layout.plot.right - layout.plot.left) / max(layout.ticks.size, 1)
    val step = max(1, ceil(room / spacing).toInt())
    return layout.ticks.filterIndexed { index, _ -> index % step == 0 }
}

private fun listNumbers(numbers: List<Int>): String =
    if (numbers.size <=
        1
    ) {
        numbers.joinToString("")
    } else {
        "${numbers.dropLast(1).joinToString(", ")} and ${numbers.last()}"
    }

/** What the graph shows, for a screen reader, in the site's words. */
fun graphSummary(
    label: String,
    points: List<GraphPoint>,
): String {
    val measured = points.mapNotNull { it.percent }
    val ahead = measured.count { it >= 0 }
    val best = points.filter { it.best }.map { it.number }
    val games = if (best.size == 1) "game" else "games"
    val bestText = if (best.isEmpty()) "" else " Best driver in $games ${listNumbers(best)}."
    val counts = "ahead in $ahead of ${plural(measured.size, "game")}, behind in ${measured.size - ahead}"
    return "$label against stock: $counts.$bestText"
}
