package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import io.github.theprismsystem.muninn.ui.theme.Size

/**
 * A column that scrolls when a large font runs it long, and fades to the ground while more of
 * it lies below, so it never ends mid-line without a sign.
 */
@Composable
fun FadingColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        Column(Modifier.verticalScroll(scroll), verticalArrangement = verticalArrangement, content = content)
        if (scroll.canScrollForward) {
            val ground = MaterialTheme.colorScheme.background
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(Size.fade)
                    .background(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground))),
            )
        }
    }
}
