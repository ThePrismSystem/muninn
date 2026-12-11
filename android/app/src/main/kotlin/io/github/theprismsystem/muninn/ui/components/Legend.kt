package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.muninn.app.Hint
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** The face-button legend along the bottom of the top screen. It lists only live actions. */
@Composable
fun Legend(
    hints: List<Hint>,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(Size.legend)
            .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(size.width, 0f), Size.seam.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.hintGap),
    ) {
        hints.forEach { hint ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.keyLabelGap),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) { hint.key.split(" ").forEach { KeyCap(it) } }
                Text(hint.label, style = MuninnType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A face button drawn as a circle; a shoulder button as a rounded rectangle. */
@Composable
private fun KeyCap(key: String) {
    val face = key.length == 1
    val shape = if (face) CircleShape else RoundedCornerShape(Radius.keyCap)
    Box(
        Modifier
            .then(if (face) Modifier.size(Size.keyCap) else Modifier.defaultMinSize(Size.keyCap, Size.keyCap))
            .border(Size.keyCapStroke, MaterialTheme.colorScheme.onSurfaceVariant, shape)
            .padding(horizontal = if (face) 0.dp else Size.keyCapPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(key, style = MuninnType.keyCap)
    }
}
