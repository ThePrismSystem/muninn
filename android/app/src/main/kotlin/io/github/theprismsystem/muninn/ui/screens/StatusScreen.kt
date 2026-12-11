package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.StatusAction
import io.github.theprismsystem.muninn.app.StatusMessage
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** What the results screens show instead of results: loading, a failure with its way out, or no results yet. */
@Composable
fun StatusScreen(
    message: StatusMessage,
    onAction: (StatusAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val button = remember { FocusRequester() }
    Column(
        modifier
            .padding(top = Space.section)
            .widthIn(max = Size.statusWidth)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Text(message.title, style = MuninnType.headline)
        Text(message.sentence, style = MuninnType.body, color = LocalSplitsColors.current.textSoft)
        message.action?.let { action ->
            val label = stringResource(if (action == StatusAction.RETRY) R.string.try_again else R.string.get_update)
            PrimaryButton(
                label,
                onClick = { onAction(action) },
                modifier = Modifier.padding(top = Space.sm).focusRequester(button),
            )
            LaunchedEffect(action) { button.requestFocus() }
        }
    }
}
