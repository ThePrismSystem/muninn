package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.COMPARING_PLAYERS_URL
import io.github.theprismsystem.muninn.results.CompareView
import io.github.theprismsystem.muninn.results.ComparedPlayer
import io.github.theprismsystem.muninn.results.TopRunView
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.GlitchFlag
import io.github.theprismsystem.muninn.ui.components.ReadoutNumber
import io.github.theprismsystem.muninn.ui.components.SampleTag
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TypeTag
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import kotlinx.coroutines.launch

/** Every player that has one game, fastest first, beside the selected one's top run and its settings. */
@Composable
fun CompareScreen(
    view: CompareView,
    selected: String?,
    sample: Boolean,
    act: (Action) -> Unit,
    openLink: (String) -> Unit,
) {
    val player = view.players.find { it.player == selected } ?: view.players.first()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rows = remember(view) { view.players.associate { it.player to FocusRequester() } }
    val runScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column {
        Breadcrumb(view.breadcrumb, sample)
        Text(
            view.title,
            style = MuninnType.headline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Space.titleGap).semantics { heading() },
        )
        Text(
            view.meta,
            style = MuninnType.label,
            color = muted,
            modifier = Modifier.padding(top = Space.titleGap),
        )
        Row(Modifier.padding(top = Space.playerRowPadding), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
            PlayerTable(
                view,
                player,
                rows,
                act,
                onFocused = {
                    act(Action.SelectPlayer(it))
                    scope.launch { runScroll.scrollTo(0) }
                },
                modifier = Modifier.weight(1f),
            )
            TopRunColumn(player, openLink, rows.getValue(player.player), runScroll)
        }
    }
}

/** The muted line naming where a results screen sits, with the Sample tag at its right. */
@Composable
internal fun Breadcrumb(
    text: String,
    sample: Boolean,
) {
    Row(Modifier.fillMaxWidth().height(Size.breadcrumbRow), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (sample) SampleTag()
    }
}

@Composable
private fun PlayerTable(
    view: CompareView,
    selected: ComparedPlayer,
    rows: Map<String, FocusRequester>,
    act: (Action) -> Unit,
    onFocused: (player: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Focus leaving the rows for a link or the rail takes "A Open" off the legend.
    Column(
        modifier
            .onFocusChanged { if (!it.hasFocus) act(Action.LeaveDrivers) }
            .verticalScroll(rememberScrollState()),
    ) {
        PlayerHeader()
        view.players.forEach { player ->
            // New data can reorder the rows, and focus has to stay with its player.
            key(player.player) {
                val row = rows.getValue(player.player)
                PlayerItem(
                    player,
                    onClick = {
                        // A tap on another row selects it, as moving to it does; the next one opens it.
                        if (player == selected) act(Action.OpenCompared(player.player)) else row.requestFocus()
                    },
                    onFocused = { onFocused(player.player) },
                    modifier = Modifier.focusRequester(row),
                )
            }
        }
        if (view.players.size > 1) {
            Text(
                stringResource(R.string.compare_note),
                style = MuninnType.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .padding(horizontal = Size.rowPadding, vertical = Space.playerRowPadding)
                        .widthIn(max = Size.noteWidth),
            )
        }
    }
    LaunchedEffect(view.game) { rows.getValue(selected.player).requestFocus() }
}

@Composable
private fun PlayerHeader() {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val style = MuninnType.caption.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val y = size.height - Size.seam.toPx() / 2
                drawLine(seam, Offset(0f, y), Offset(size.width, y), Size.seam.toPx())
            }.padding(start = Size.rowPadding, end = Size.rowPadding, bottom = Space.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(stringResource(R.string.column_player), style = style, modifier = Modifier.weight(1f))
        Measure(stringResource(R.string.column_low), style, Size.lowColumn)
        Measure(stringResource(R.string.column_stutters), style, Size.stuttersColumn, maxLines = 2)
        Measure(stringResource(R.string.column_average), style, Size.averageColumn)
    }
}

@Composable
private fun PlayerItem(
    player: ComparedPlayer,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val colors = LocalSplitsColors.current
    SplitRowFrame(onClick = onClick, onFocused = onFocused, vertical = Space.md, modifier = modifier) { focused ->
        val quiet = if (focused) colors.textOnFocus else muted
        val measured = if (player.ranked) MaterialTheme.colorScheme.onSurface else quiet
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Text(player.name, style = MuninnType.splitName, modifier = Modifier.weight(1f, fill = false))
                TypeTag(player.kind)
            }
            Text(player.caption, style = MuninnType.caption, color = quiet)
            if (player.flagged) GlitchFlag(stringResource(R.string.flag_breaks_game))
        }
        // As on the site, a player with no frame rate shows none of its numbers.
        val rated = player.averageFps != null
        Measure(if (rated) player.onePercentLowFps else "", MuninnType.number.copy(color = measured), Size.lowColumn)
        Measure(
            if (rated) player.stuttersPerMinute else "",
            MuninnType.number.copy(color = measured),
            Size.stuttersColumn,
        )
        Measure(
            player.averageFps ?: stringResource(R.string.not_available),
            MuninnType.largeDelta.copy(color = if (player.leads) colors.best else measured),
            Size.averageColumn,
        )
    }
}

@Composable
private fun Measure(
    text: String,
    style: TextStyle,
    width: Dp,
    maxLines: Int = 1,
) {
    Text(text, style = style, textAlign = TextAlign.End, maxLines = maxLines, modifier = Modifier.width(width))
}

/** Left goes back to the player's row; it would otherwise reach the rail once the column has scrolled. */
private fun Modifier.leftTo(row: FocusRequester): Modifier = focusProperties { left = row }

/** The selected player's fastest run, with its settings. It scrolls, and both its links take focus. */
@Composable
private fun TopRunColumn(
    player: ComparedPlayer,
    openLink: (String) -> Unit,
    row: FocusRequester,
    scroll: ScrollState,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    FadingColumn(
        Modifier
            .width(Size.readoutColumn)
            .fillMaxHeight()
            .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(0f, size.height), Size.seam.toPx()) }
            .padding(start = Space.lg, top = Space.titleGap, bottom = Space.sm),
        scroll = scroll,
    ) {
        Text(stringResource(R.string.top_run_of, player.name), style = MuninnType.title)
        val run = player.topRun
        if (run == null) {
            Text(
                stringResource(R.string.no_top_run),
                style = MuninnType.body,
                color = LocalSplitsColors.current.textSoft,
                modifier = Modifier.padding(top = Space.readoutGap),
            )
        } else {
            TopRunBody(run, player.player, openLink, row)
        }
        TextLink(
            stringResource(R.string.how_players_compare),
            onClick = { openLink(COMPARING_PLAYERS_URL) },
            modifier = Modifier.leftTo(row).padding(top = Space.md),
        )
    }
}

@Composable
private fun TopRunBody(
    run: TopRunView,
    player: String,
    openLink: (String) -> Unit,
    row: FocusRequester,
) {
    val soft = LocalSplitsColors.current.textSoft
    ReadoutNumber(run.averageFps, best = false, key = player)
    Text(run.unitAndDriver, style = MuninnType.body, color = soft, modifier = Modifier.padding(top = Space.sm))
    run.source?.let { source ->
        TextLink(
            stringResource(R.string.get_it_from, source.repository),
            onClick = { openLink(source.url) },
            modifier = Modifier.leftTo(row).padding(top = Space.xs),
        )
    }
    Column(Modifier.padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.titleGap)) {
        FactLine(stringResource(R.string.column_low), run.onePercentLowFps, MuninnType.number)
        FactLine(stringResource(R.string.stutters_a_minute), run.stuttersPerMinute, MuninnType.number)
        run.facts.forEach { FactLine(it.label, it.value, MuninnType.label) }
    }
    val origin = listOfNotNull(run.origin, stringResource(R.string.minor_glitches).takeIf { run.minorGlitches })
    Text(
        origin.joinToString(" · "),
        style = MuninnType.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Space.md),
    )
}

@Composable
private fun FactLine(
    label: String,
    value: String,
    style: TextStyle,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
        Text(
            label,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(Size.factLabel).alignByBaseline(),
        )
        Text(value, style = style, modifier = Modifier.weight(1f).alignByBaseline())
    }
}
