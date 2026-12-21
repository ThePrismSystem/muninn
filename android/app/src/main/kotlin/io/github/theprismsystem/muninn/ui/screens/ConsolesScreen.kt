package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.Screen
import io.github.theprismsystem.muninn.results.ConsoleSection
import io.github.theprismsystem.muninn.results.PlayerRow
import io.github.theprismsystem.muninn.ui.components.DeltaText
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TypeTag
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/**
 * Consoles on the left with their player counts; the focused console's players on the right,
 * each with its answer and the recommended driver's lead.
 */
@Composable
fun ConsolesScreen(
    sections: List<ConsoleSection>,
    selected: ConsoleSection,
    act: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val consoles = remember(sections) { sections.associate { it.console to FocusRequester() } }
    val firstPlayer = remember(selected.console) { FocusRequester() }
    val selectedConsole = consoles.getValue(selected.console)
    LaunchedEffect(Unit) { selectedConsole.requestFocus() }
    Row(modifier.padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
        ConsoleList(sections, selected, consoles, act) { firstPlayer.requestFocus() }
        PlayerList(selected, firstPlayer, selectedConsole, act, Modifier.weight(1f))
    }
}

@Composable
private fun ConsoleList(
    sections: List<ConsoleSection>,
    selected: ConsoleSection,
    requesters: Map<String, FocusRequester>,
    act: (Action) -> Unit,
    openPlayers: () -> Unit,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val onFocus = LocalSplitsColors.current.textOnFocus
    Column(
        Modifier
            .width(Size.consoleList)
            .fillMaxHeight()
            .drawBehind {
                val x = size.width - Size.seam.toPx() / 2
                drawLine(seam, Offset(x, 0f), Offset(x, size.height), Size.seam.toPx())
            }.padding(end = Space.consoleListEnd)
            .verticalScroll(rememberScrollState()),
    ) {
        sections.forEach { section ->
            val row = requesters.getValue(section.console)
            SplitRowFrame(
                // A tap selects another console, as moving to it does; on the selected one it opens the players.
                onClick = { if (section == selected) openPlayers() else row.requestFocus() },
                seam = false,
                onFocused = { act(Action.SelectConsole(section.console)) },
                modifier = Modifier.height(Size.compactRow).focusRequester(row),
            ) { focused ->
                Text(
                    section.name,
                    style = MuninnType.body,
                    fontWeight = if (section == selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    section.summary,
                    style = MuninnType.caption,
                    color = if (focused) onFocus else muted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PlayerList(
    section: ConsoleSection,
    first: FocusRequester,
    console: FocusRequester,
    act: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.console_players, section.name),
            style = MuninnType.label,
            fontWeight = FontWeight.Medium,
            color = muted,
            modifier = Modifier.padding(start = Size.rowPadding, bottom = Space.xs),
        )
        section.players.forEachIndexed { index, row ->
            PlayerRowItem(
                row,
                onClick = { act(Action.Open(Screen.Player(section.console, row.player))) },
                modifier =
                    Modifier
                        .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .focusProperties { left = console },
            )
        }
        SplitRowFrame(
            onClick = { act(Action.Open(Screen.ConsoleGames(section.console, game = null))) },
            vertical = Space.playerRowPadding,
            modifier = Modifier.fillMaxWidth().focusProperties { left = console },
        ) { _ ->
            Text(stringResource(R.string.compare_by_game), style = MuninnType.title)
        }
        Text(
            stringResource(R.string.missing_player),
            style = MuninnType.label,
            color = muted,
            modifier =
                Modifier
                    .padding(
                        start = Size.rowPadding,
                        top = Space.playerRowPadding,
                    ).widthIn(max = Size.noteWidth),
        )
    }
}

@Composable
private fun PlayerRowItem(
    row: PlayerRow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SplitRowFrame(onClick = onClick, vertical = Space.playerRowPadding, modifier = modifier) { focused ->
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Text(
                    row.name,
                    style = MuninnType.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, false),
                )
                TypeTag(row.kind)
            }
            Text(
                row.line,
                style = MuninnType.body,
                color = if (focused) LocalSplitsColors.current.textOnFocus else LocalSplitsColors.current.textSoft,
                modifier = Modifier.padding(top = Space.lineGap),
            )
        }
        Spacer(Modifier.width(Space.lg))
        row.delta?.let { DeltaText(it, large = true, best = row.best) }
    }
}
