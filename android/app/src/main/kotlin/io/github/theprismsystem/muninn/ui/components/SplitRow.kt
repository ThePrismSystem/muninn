package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size

private val RowShape = RoundedCornerShape(Radius.row)

/**
 * An unboxed row: a 1 dp seam below at rest, the focus fill and border when focused. The
 * border draws inside the padding, so content stays put when focus lands.
 */
@Composable
fun SplitRowFrame(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    seam: Boolean = true,
    vertical: Dp = 0.dp,
    /** Drawn as focused without taking focus: the bottom screen's picked game. */
    highlighted: Boolean = false,
    onFocused: () -> Unit = {},
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    val focusable = rememberFocusable()
    val focused = (focusable.focused && !LocalQuietFocus.current) || highlighted
    val seamColor = MaterialTheme.colorScheme.outlineVariant
    val frame = animateFrame(focused)
    Row(
        modifier
            .onFocusChanged { if (it.isFocused) onFocused() }
            .control(focusable, onClick)
            .drawBehind {
                if (seam && !focused) {
                    val y = size.height - Size.seam.toPx() / 2
                    drawLine(seamColor, Offset(0f, y), Offset(size.width, y), Size.seam.toPx())
                }
            }.frame(frame, RowShape)
            .padding(PaddingValues(horizontal = Size.rowPadding, vertical = vertical)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content(focused)
    }
}
