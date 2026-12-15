package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val ControlShape = RoundedCornerShape(Radius.control)
private val PillShape = RoundedCornerShape(Radius.pill)

/** A small action such as "Change device": panel fill, strong seam outline, 8 dp corners. */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val focusable = rememberFocusable()
    val colors = LocalSplitsColors.current
    val frame =
        animateFrame(
            focusable.focused,
            rest = MaterialTheme.colorScheme.surfaceContainer,
            restBorder = colors.seamStrong,
        )
    Box(
        modifier
            .height(Size.tonalButton)
            .control(focusable, onClick)
            .frame(frame, ControlShape)
            .padding(horizontal = Size.rowPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.keyLabelGap),
        ) {
            Text(text, style = MuninnType.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
            icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(Size.buttonIcon)) }
        }
    }
}

/**
 * The one primary action on a screen: a chalk pill with timer black text, never blue. Focus
 * draws a 2 dp ring outside it, past a 2 dp gap, in space the button always reserves.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Fill the column it sits in, as at the foot of a Record screen's right column. */
    wide: Boolean = false,
) {
    val focusable = rememberFocusable()
    val colors = LocalSplitsColors.current
    val ring = if (focusable.focused) colors.focus else Color.Transparent
    Box(
        modifier
            .control(focusable, onClick, enabled)
            .border(Size.focusBorder, ring, PillShape)
            .padding(Size.focusBorder + Size.focusGap),
    ) {
        Box(
            Modifier
                .then(if (wide) Modifier.fillMaxWidth() else Modifier)
                .height(Size.primaryButton)
                .background(
                    if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    PillShape,
                ).padding(horizontal = Size.primaryButtonPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                style = MuninnType.splitName,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary else colors.disabledText,
                maxLines = 1,
            )
        }
    }
}

/**
 * The second action beside or under a primary one: a transparent pill with a 1 dp outline and
 * chalk text. Focus draws the same ring and gap as the primary button.
 */
@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Fill the column it sits in, under a wide primary button. */
    wide: Boolean = false,
) {
    val focusable = rememberFocusable()
    val ring = if (focusable.focused) LocalSplitsColors.current.focus else Color.Transparent
    Box(
        modifier
            .control(focusable, onClick, enabled = true)
            .border(Size.focusBorder, ring, PillShape)
            .padding(Size.focusBorder + Size.focusGap),
    ) {
        Box(
            Modifier
                .then(if (wide) Modifier.fillMaxWidth() else Modifier)
                .height(Size.primaryButton)
                .border(Size.seam, MaterialTheme.colorScheme.outline, PillShape)
                .padding(horizontal = Size.primaryButtonPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = MuninnType.splitName, maxLines = 1)
        }
    }
}
