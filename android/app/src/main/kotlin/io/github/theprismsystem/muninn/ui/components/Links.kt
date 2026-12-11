package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size

/** Opens a link in the browser; a device with no browser to take it does nothing rather than crash. */
@Composable
fun rememberOpenLink(): (String) -> Unit {
    val handler = LocalUriHandler.current
    return { url ->
        try {
            handler.openUri(url)
        } catch (_: IllegalArgumentException) {
            // No app on the device can open the link.
        }
    }
}

private val LinkShape = RoundedCornerShape(Radius.tag)

/**
 * An underlined link in soft text: the method, a repository, the data page. It shifts left by its
 * padding, so its words, not its focus ring, line up with the column.
 */
@Composable
fun TextLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusable = rememberFocusable()
    Text(
        text,
        style = MuninnType.label,
        color = LocalSplitsColors.current.textSoft,
        textDecoration = TextDecoration.Underline,
        modifier =
            modifier
                .offset(x = -Size.tagPaddingX)
                .control(focusable, onClick, role = Role.Button)
                .frame(animateFrame(focusable.focused, restBorderWidth = Size.focusBorder), LinkShape)
                .padding(horizontal = Size.tagPaddingX, vertical = Size.tagPaddingY),
    )
}
