package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.muninn.results.GraphLayout
import io.github.theprismsystem.muninn.results.GraphPadding
import io.github.theprismsystem.muninn.results.GraphPoint
import io.github.theprismsystem.muninn.results.Trend
import io.github.theprismsystem.muninn.results.deltaGraph
import io.github.theprismsystem.muninn.results.visibleTicks
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.SplitsColors

private const val FILL_ALPHA = 0.14f
private const val STOCK = "stock"

/** The graph's colors and label styles, read once from the theme. */
private class GraphInk(
    val signal: SplitsColors,
    val seam: Color,
    val muted: Color,
    val axis: TextStyle,
    val stock: TextStyle,
)

/**
 * One driver's lead over stock, game by game: seam gridlines with mono labels, the stock line,
 * green above stock and red below with a light fill, and gold points where it is the best driver.
 */
@Composable
fun DeltaGraphView(
    points: List<GraphPoint>,
    summary: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = MuninnType.dataSmall.copy(fontSize = 10.sp)
    val ink =
        GraphInk(
            signal = colors,
            seam = scheme.outlineVariant,
            muted = scheme.onSurfaceVariant,
            axis = label.copy(color = scheme.onSurfaceVariant),
            stock = MuninnType.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface),
        )
    Canvas(modifier.fillMaxWidth().height(Size.graphHeight).semantics { contentDescription = summary }) {
        val pad =
            GraphPadding(
                top = Size.graphTop.toPx(),
                right = Size.graphRight.toPx(),
                bottom = Size.graphTicks.toPx(),
                left = Size.graphLabelColumn.toPx(),
            )
        val layout = deltaGraph(points, size.width, size.height, pad)
        drawGrid(layout, ink, measurer)
        drawLead(layout, ink)
        layout.points.forEach { point ->
            val color =
                when {
                    point.best -> ink.signal.best
                    point.trend == Trend.BEHIND -> ink.signal.behind
                    else -> ink.signal.ahead
                }
            drawCircle(color, (if (point.best) Size.bestPoint else Size.point).toPx(), Offset(point.x, point.y))
        }
        visibleTicks(layout, Size.graphTickRoom.toPx()).forEach { tick ->
            val text = measurer.measure(tick.label, ink.axis)
            drawText(text, topLeft = Offset(tick.x - text.size.width / 2f, size.height - text.size.height))
        }
    }
}

private fun DrawScope.drawGrid(
    layout: GraphLayout,
    ink: GraphInk,
    measurer: TextMeasurer,
) {
    layout.gridlines.forEach { line ->
        val stock = line.label == STOCK
        drawLine(
            if (stock) ink.muted else ink.seam,
            Offset(layout.plot.left, line.y),
            Offset(layout.plot.right, line.y),
            (if (stock) Size.graphStockLine else Size.seam).toPx(),
        )
        val text = measurer.measure(line.label, if (stock) ink.stock else ink.axis)
        drawText(text, topLeft = Offset(0f, line.y - text.size.height / 2f))
    }
}

/** The line through the measured games, and the area between it and stock: green above, red below. */
private fun DrawScope.drawLead(
    layout: GraphLayout,
    ink: GraphInk,
) {
    val plotted = layout.points
    if (plotted.size < 2) return
    val line = Path().apply { plotted.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    val area =
        Path().apply {
            moveTo(plotted.first().x, layout.stockY)
            plotted.forEach { lineTo(it.x, it.y) }
            lineTo(plotted.last().x, layout.stockY)
            close()
        }
    val stroke = Stroke(width = Size.graphLine.toPx(), join = StrokeJoin.Round)
    clipRect(bottom = layout.stockY) {
        drawPath(area, ink.signal.ahead, alpha = FILL_ALPHA)
        drawPath(line, ink.signal.ahead, style = stroke)
    }
    clipRect(top = layout.stockY) {
        drawPath(area, ink.signal.behind, alpha = FILL_ALPHA)
        drawPath(line, ink.signal.behind, style = stroke)
    }
}
