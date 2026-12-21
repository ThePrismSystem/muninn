package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.AppState
import io.github.theprismsystem.muninn.app.Screen
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.bottomPrompt
import io.github.theprismsystem.muninn.app.dataView
import io.github.theprismsystem.muninn.app.focusedPanel
import io.github.theprismsystem.muninn.app.gamesFooter
import io.github.theprismsystem.muninn.app.openGame
import io.github.theprismsystem.muninn.app.top
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import java.time.ZoneId

/** The second display: the driver the top screen has focused, or a pointer to the players. */
@Composable
fun BottomScreen(
    state: AppState,
    act: (Action) -> Unit,
    zone: ZoneId,
    sessions: SessionState,
    modifier: Modifier = Modifier,
) {
    val openLink = rememberOpenLink()
    val panel = remember(state.data, state.group, state.stack, state.focusedDriver, zone) { focusedPanel(state, zone) }
    val frame =
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = Size.bottomSide, end = Size.bottomSide, top = Size.bottomTop)
    if (state.top == Screen.Record) {
        SessionCompanion(sessions, frame)
    } else if (panel != null) {
        DriverPanelScreen(panel, onGame = {
            act(Action.PickGame(it))
        }, openLink, frame, state.picking, footer = { gamesFooter(it, state) }, open = openGame(state))
    } else {
        Column(frame, verticalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterVertically)) {
            dataView(state, zone).updated?.let { Text(it, style = MuninnType.title) }
            Text(
                bottomPrompt(state) ?: stringResource(R.string.open_a_player),
                style = MuninnType.body,
                color = LocalSplitsColors.current.textSoft,
            )
        }
    }
}
