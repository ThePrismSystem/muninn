package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val FieldShape = RoundedCornerShape(Radius.control)
private const val SELECTION_ALPHA = 0.4f

/** A one-line text box: panel fill and a strong seam at rest, the focus fill and border when focused. */
@Composable
private fun FramedField(
    state: TextFieldState,
    placeholder: String,
    style: TextStyle,
    keyboard: KeyboardOptions,
    modifier: Modifier = Modifier,
    /** Off where a label over the field already names it. */
    showPlaceholder: Boolean = true,
) {
    val colors = LocalSplitsColors.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frame = animateFrame(focused, rest = scheme.surfaceContainer, restBorder = colors.seamStrong)
    CompositionLocalProvider(
        LocalTextSelectionColors provides TextSelectionColors(colors.focus, colors.focus.copy(alpha = SELECTION_ALPHA)),
    ) {
        BasicTextField(
            state,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = style.copy(color = scheme.onSurface),
            keyboardOptions = keyboard,
            cursorBrush = SolidColor(colors.focus),
            interactionSource = interaction,
            modifier = modifier.height(Size.field).semantics { contentDescription = placeholder },
            decorator =
                TextFieldDecorator { inner ->
                    Box(
                        Modifier.frame(frame, FieldShape).padding(horizontal = Size.rowPadding),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.text.isEmpty() && showPlaceholder) {
                            Text(placeholder, style = style, color = scheme.onSurfaceVariant, maxLines = 1)
                        }
                        inner()
                    }
                },
        )
    }
}

/** A labeled field for a measured number, such as an average FPS, on the decimal keyboard. */
@Composable
fun NumberField(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    /** Off where the row already names the field, as for the setup's other target. */
    showLabel: Boolean = true,
) {
    Column(modifier.width(Size.fieldWidth), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (showLabel) Text(label, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FramedField(
            state,
            placeholder = label,
            style = MuninnType.number,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
            showPlaceholder = !showLabel,
        )
    }
}

/** A search box over a list. */
@Composable
fun SearchField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    FramedField(
        state,
        placeholder = placeholder,
        style = MuninnType.body,
        keyboard = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier,
    )
}
