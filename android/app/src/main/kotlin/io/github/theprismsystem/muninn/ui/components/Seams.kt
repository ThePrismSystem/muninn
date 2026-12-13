package io.github.theprismsystem.muninn.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.github.theprismsystem.muninn.ui.theme.Size

/** A 1 dp seam along the bottom edge, drawn while [show] holds. */
fun Modifier.seamBelow(
    color: Color,
    show: Boolean = true,
): Modifier =
    drawBehind {
        if (show) {
            val y = size.height - Size.seam.toPx() / 2
            drawLine(color, Offset(0f, y), Offset(size.width, y), Size.seam.toPx())
        }
    }

/** A 1 dp seam along the top edge. */
fun Modifier.seamAbove(color: Color): Modifier =
    drawBehind { drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), Size.seam.toPx()) }

/** A 1 dp seam down the start edge. */
fun Modifier.seamStart(color: Color): Modifier =
    drawBehind { drawLine(color, Offset(0f, 0f), Offset(0f, size.height), Size.seam.toPx()) }
