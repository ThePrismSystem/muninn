package io.github.theprismsystem.muninn.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** The Splits Board: Material structure with Muninn's palette, type and signal colors. */
@Composable
fun MuninnTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MuninnColors, typography = MuninnTypography) {
        CompositionLocalProvider(
            LocalSplitsColors provides DarkSplits,
            LocalContentColor provides MuninnColors.onSurface,
            LocalTextStyle provides MuninnType.body,
            content = content,
        )
    }
}
