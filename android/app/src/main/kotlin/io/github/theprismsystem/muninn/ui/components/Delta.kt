package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.muninn.results.Delta
import io.github.theprismsystem.muninn.results.Trend
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/**
 * A lead over stock in mono 700: gold when it is the best driver's, muted when the driver
 * isn't ranked, else green or red with its triangle. Even stays chalk with no arrow.
 */
@Composable
fun DeltaText(
    delta: Delta,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    best: Boolean = false,
    muted: Boolean = false,
    /** Shrink the number to fit a fixed cell, as in the game table, rather than clip it. */
    fit: Boolean = false,
) {
    val color = deltaColor(delta, best, muted)
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(Space.triangleGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (delta.trend != Trend.EVEN && !muted) {
            Icon(
                if (delta.trend == Trend.AHEAD) MuninnIcons.up else MuninnIcons.down,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(Size.triangle),
            )
        }
        val style = if (large) MuninnType.largeDelta else MuninnType.delta
        Text(
            delta.text,
            style = style,
            fontWeight = if (muted) FontWeight.Medium else null,
            color = color,
            maxLines = 1,
            autoSize = if (fit) TextAutoSize.StepBased(minFontSize = FIT_MIN, maxFontSize = style.fontSize) else null,
        )
    }
}

/** Gold for the best, green ahead, red behind, chalk even; muted rows lose both color and triangle. */
@Composable
fun deltaColor(
    delta: Delta,
    best: Boolean = false,
    muted: Boolean = false,
): Color {
    val colors = LocalSplitsColors.current
    return when {
        muted -> MaterialTheme.colorScheme.onSurfaceVariant
        best -> colors.best
        delta.trend == Trend.AHEAD -> colors.ahead
        delta.trend == Trend.BEHIND -> colors.behind
        else -> MaterialTheme.colorScheme.onSurface
    }
}

private val FIT_MIN = 10.sp
