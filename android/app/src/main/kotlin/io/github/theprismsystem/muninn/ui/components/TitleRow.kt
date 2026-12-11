package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** The 34 dp row at the top of the main column: the screen's title and context, then its status and actions. */
@Composable
fun TitleRow(
    title: String,
    modifier: Modifier = Modifier,
    context: String? = null,
    sample: Boolean = false,
    onTitle: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(Size.titleRow),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            if (onTitle == null) {
                Text(
                    title,
                    style = MuninnType.screenTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline().semantics { heading() },
                )
            } else {
                TitleSwitcher(title, onTitle, Modifier.alignByBaseline())
            }
            if (context != null) {
                Text(
                    context,
                    style = MuninnType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalAlignment = Alignment.CenterVertically) {
            if (sample) SampleTag()
            actions()
        }
    }
}

/** The console switcher: the title with a chevron, which goes back to the consoles list. */
@Composable
private fun TitleSwitcher(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusable = rememberFocusable()
    Row(
        modifier
            .offset(x = -Size.tagPaddingX)
            .control(focusable, onClick)
            .frame(animateFrame(focusable.focused, restBorderWidth = Size.focusBorder), RoundedCornerShape(Radius.row))
            .padding(horizontal = Size.tagPaddingX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.titleGap),
    ) {
        Text(title, style = MuninnType.screenTitle, maxLines = 1, modifier = Modifier.semantics { heading() })
        Icon(MuninnIcons.chevronDown, contentDescription = null, modifier = Modifier.size(Size.chevron))
    }
}
