package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.theprismsystem.muninn.results.Tab
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val TabShape = RoundedCornerShape(Radius.row)

/** The console's players in this GPU group. L1 and R1 move between them; a tap or A picks one. */
@Composable
fun PlayerTabs(
    tabs: List<Tab>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    // More players than fit scroll sideways; the current one is kept in view.
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val y = size.height - Size.seam.toPx() / 2
                drawLine(seam, Offset(0f, y), Offset(size.width, y), Size.seam.toPx())
            }.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        tabs.forEach { tab -> PlayerTab(tab) { onSelect(tab.player) } }
    }
}

@Composable
private fun PlayerTab(
    tab: Tab,
    onClick: () -> Unit,
) {
    val focusable = rememberFocusable()
    val colors = LocalSplitsColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val inView = remember { BringIntoViewRequester() }
    if (tab.current) LaunchedEffect(Unit) { inView.bringIntoView() }
    Row(
        Modifier
            .bringIntoViewRequester(inView)
            .semantics { selected = tab.current }
            .control(focusable, onClick, role = Role.Tab)
            .frame(animateFrame(focusable.focused, restBorderWidth = Size.focusBorder), TabShape)
            .drawBehind {
                if (tab.current) {
                    val y = size.height - Size.tabUnderline.toPx() / 2
                    drawLine(colors.focus, Offset(0f, y), Offset(size.width, y), Size.tabUnderline.toPx())
                }
            }.padding(start = Space.tabSide, end = Space.tabSide, top = Space.tabTop, bottom = Space.tabBottom),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Text(
            tab.name,
            style = MuninnType.splitName,
            fontWeight = if (tab.current) FontWeight.Bold else FontWeight.SemiBold,
            color = if (tab.current) MaterialTheme.colorScheme.onSurface else muted,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        TypeLabel(tab.kind, Modifier.alignByBaseline())
    }
}
