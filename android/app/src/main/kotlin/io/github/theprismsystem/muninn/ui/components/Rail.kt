package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size

private val IndicatorShape = RoundedCornerShape(Radius.railIndicator)

/** The 84 dp navigation rail: the wordmark, then Results and Data. Plan 6 adds Record. */
@Composable
fun Rail(
    current: RailItem,
    onSelect: (RailItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier
            .width(Size.railWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .drawBehind {
                val x = size.width - Size.seam.toPx() / 2
                drawLine(seam, Offset(x, 0f), Offset(x, size.height), Size.seam.toPx())
            }.padding(top = Size.railTop),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Size.railGap),
    ) {
        Text(
            stringResource(R.string.app_name),
            style = MuninnType.wordmark,
            modifier = Modifier.padding(bottom = Size.railLabelGap),
        )
        RailButton(MuninnIcons.results, stringResource(R.string.rail_results), current == RailItem.RESULTS) {
            onSelect(RailItem.RESULTS)
        }
        RailButton(
            MuninnIcons.data,
            stringResource(R.string.rail_data),
            current == RailItem.DATA,
        ) { onSelect(RailItem.DATA) }
    }
}

@Composable
private fun RailButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val focusable = rememberFocusable()
    val colors = LocalSplitsColors.current
    val frame = animateFrame(focusable.focused, rest = if (active) colors.focusFill else Color.Transparent)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .semantics { selected = active }
            .control(focusable, onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Size.railLabelGap),
    ) {
        Box(
            Modifier.size(Size.railIndicatorWidth, Size.railIndicatorHeight).frame(frame, IndicatorShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) colors.focus else muted,
                modifier = Modifier.size(Size.railIcon),
            )
        }
        Text(
            label,
            style = MuninnType.caption,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onSurface else muted,
        )
    }
}
