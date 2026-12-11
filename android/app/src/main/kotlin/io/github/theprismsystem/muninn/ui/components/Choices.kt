package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val CardShape = RoundedCornerShape(Radius.choice)
private val SegmentShape = RoundedCornerShape(Radius.control)

/** A 68 dp choice card: a bold name over a muted detail, with a check on the one chosen. */
@Composable
fun ChoiceCard(
    title: String,
    detail: String?,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusable = rememberFocusable()
    val colors = LocalSplitsColors.current
    Row(
        modifier
            .heightIn(min = Size.choiceCard)
            .semantics { selected = chosen }
            .control(focusable, onClick, role = Role.RadioButton)
            .frame(
                animateFrame(focusable.focused, MaterialTheme.colorScheme.surfaceContainer, colors.seamStrong),
                CardShape,
            ).padding(horizontal = Size.cardPadding, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MuninnType.cardTitle)
            detail?.let { Text(it, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (chosen) Icon(MuninnIcons.check, contentDescription = null, modifier = Modifier.size(Size.check))
    }
}

/** A segmented control: the selected segment takes a strong seam fill; selection is never blue. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    val scheme = MaterialTheme.colorScheme
    Row(modifier.frame(Frame(MaterialTheme.colorScheme.background, colors.seamStrong, Size.seam), SegmentShape)) {
        options.forEachIndexed { index, option ->
            val focusable = rememberFocusable()
            val chosen = index == selected
            Box(
                Modifier
                    .height(Size.tonalButton)
                    .semantics { this.selected = chosen }
                    .control(focusable, { onSelect(index) }, role = Role.RadioButton)
                    .frame(
                        animateFrame(
                            focusable.focused,
                            if (chosen) colors.seamStrong else MaterialTheme.colorScheme.background,
                        ),
                        SegmentShape,
                    ).padding(horizontal = Size.segmentPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option,
                    style = MuninnType.label,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                    color = if (chosen) scheme.onSurface else scheme.onSurfaceVariant,
                )
            }
        }
    }
}
