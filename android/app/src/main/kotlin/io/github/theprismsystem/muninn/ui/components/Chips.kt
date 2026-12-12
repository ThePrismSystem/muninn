package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val ChipShape = RoundedCornerShape(Radius.control)

@Composable
private fun ChipContent(
    icon: ImageVector?,
    label: String,
    color: Color,
) {
    icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(Size.buttonIcon)) }
    Text(
        label,
        style = MuninnType.label,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A driver in a session: chosen ones take the chip fill and a check; selection is never blue. */
@Composable
fun DriverChip(
    label: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusable = rememberFocusable()
    val scheme = MaterialTheme.colorScheme
    val frame =
        animateFrame(
            focusable.focused,
            rest = if (chosen) scheme.surfaceContainerHigh else Color.Transparent,
            restBorder = LocalSplitsColors.current.seamStrong,
        )
    Row(
        modifier
            .height(Size.chip)
            .semantics { selected = chosen }
            .control(focusable, onClick, role = Role.Checkbox)
            .frame(frame, ChipShape)
            .padding(horizontal = Size.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.keyLabelGap),
    ) {
        ChipContent(
            if (chosen) MuninnIcons.check else null,
            label,
            if (chosen) scheme.onSurface else scheme.onSurfaceVariant,
        )
    }
}

/** "Add driver": a dashed outline with a plus, in muted text. */
@Composable
fun AddChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusable = rememberFocusable()
    val frame = animateFrame(focusable.focused)
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier
            .height(Size.chip)
            .control(focusable, onClick)
            .drawBehind {
                val dash = Size.dash.toPx()
                drawRoundRect(
                    outline,
                    cornerRadius = CornerRadius(Radius.control.toPx()),
                    style = Stroke(Size.seam.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                )
            }.frame(frame, ChipShape)
            .padding(horizontal = Size.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.keyLabelGap),
    ) {
        ChipContent(MuninnIcons.plus, label, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
