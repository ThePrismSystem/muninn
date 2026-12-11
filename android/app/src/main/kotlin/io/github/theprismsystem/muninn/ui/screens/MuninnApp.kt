package io.github.theprismsystem.muninn.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.AppState
import io.github.theprismsystem.muninn.app.DataState
import io.github.theprismsystem.muninn.app.RELEASES_URL
import io.github.theprismsystem.muninn.app.Screen
import io.github.theprismsystem.muninn.app.StatusAction
import io.github.theprismsystem.muninn.app.hints
import io.github.theprismsystem.muninn.app.onKey
import io.github.theprismsystem.muninn.app.statusMessage
import io.github.theprismsystem.muninn.results.groupLine
import io.github.theprismsystem.muninn.results.homeView
import io.github.theprismsystem.muninn.ui.components.Legend
import io.github.theprismsystem.muninn.ui.components.Rail
import io.github.theprismsystem.muninn.ui.components.RailItem
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.theme.Size

/** The top screen: rail, the screen on top of the stack, and the face-button legend. */
@Composable
fun MuninnApp(
    state: AppState,
    act: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = state.stack.size > 1 || state.picking != null) { act(Action.Back) }
    Row(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { onKey(it.nativeKeyEvent.keyCode, it.type == KeyEventType.KeyDown, state, act) },
    ) {
        Rail(
            current = if (state.stack.last() == Screen.Data) RailItem.DATA else RailItem.RESULTS,
            onSelect = { act(if (it == RailItem.DATA) Action.RailData else Action.RailResults) },
        )
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = Size.mainSide, end = Size.mainSide, top = Size.mainTop),
        ) {
            Box(Modifier.weight(1f)) { TopScreen(state, act) }
            Legend(hints(state))
        }
    }
}

@Composable
private fun TopScreen(
    state: AppState,
    act: (Action) -> Unit,
) {
    when (state.stack.last()) {
        Screen.Device -> TitleRow(stringResource(R.string.device_title))
        Screen.Data -> TitleRow(stringResource(R.string.data_title))
        else -> ResultsScreen(state, act)
    }
}

/** The consoles, player, game and game-list screens, or the status in their place. */
@Composable
private fun ResultsScreen(
    state: AppState,
    act: (Action) -> Unit,
) {
    val ready = state.data as? DataState.Ready
    val openLink = rememberOpenLink()
    val changeDevice: @Composable () -> Unit = {
        TonalButton(stringResource(R.string.change_device), onClick = { act(Action.Open(Screen.Device)) })
    }
    Column {
        TitleRow(
            stringResource(R.string.results_title),
            context = ready?.let { groupLine(it.data.catalog, state.group) },
            sample = ready?.sample == true,
        ) { if (ready != null) changeDevice() }
        val message = statusMessage(state.data, state.group)
        val top = state.stack.last()
        when {
            message != null ->
                StatusScreen(message, onAction = { action ->
                    if (action == StatusAction.RETRY) act(Action.Refresh) else openLink(RELEASES_URL)
                })
            ready != null && top is Screen.Consoles -> {
                val sections = remember(ready.data, state.group) { homeView(ready.data, state.group) }
                ConsolesScreen(sections, sections.find { it.console == top.console } ?: sections.first(), act)
            }
        }
    }
}
