package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.results.DriverPanel
import io.github.theprismsystem.muninn.results.PanelGame
import io.github.theprismsystem.muninn.results.graphSummary
import io.github.theprismsystem.muninn.ui.components.DeltaGraphView
import io.github.theprismsystem.muninn.ui.components.DeltaText
import io.github.theprismsystem.muninn.ui.components.SampleTag
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/**
 * One driver for one player: its name and source, the lead graph, and the player's numbered
 * games. The bottom screen shows it beside the top screen; on one display it is [Screen.Games].
 */
@Composable
fun DriverPanelScreen(
    panel: DriverPanel,
    onGame: (String) -> Unit,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    picking: Int? = null,
    /** On the bottom screen: the line under the games, given how many sit below the fold. The
     *  list takes no focus there. */
    footer: ((hidden: Int) -> String)? = null,
    sample: Boolean = false,
    /** The game open on the top screen, marked in the list. */
    open: String? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bottom = footer != null
    Column(modifier) {
        if (!bottom) {
            Row(
                Modifier.fillMaxWidth().height(Size.breadcrumbRow).padding(bottom = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(panel.breadcrumb, style = MuninnType.label, color = muted, modifier = Modifier.weight(1f))
                if (sample) SampleTag()
            }
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            Column(Modifier.weight(1f)) {
                Text(panel.heading, style = MuninnType.panelHeading, modifier = Modifier.semantics { heading() })
                panel.sourceLine?.let {
                    Text(it, style = MuninnType.caption, color = muted, modifier = Modifier.padding(top = Space.xs))
                }
            }
            panel.releaseUrl?.let { url ->
                TonalButton(
                    stringResource(R.string.release_page),
                    onClick = { openLink(url) },
                    icon = MuninnIcons.external,
                )
            }
        }
        val graph = panel.graph
        if (graph != null) {
            Text(
                stringResource(R.string.graph_caption),
                style = MuninnType.caption,
                color = muted,
                modifier = Modifier.padding(top = Space.md, bottom = Space.xs),
            )
            DeltaGraphView(graph, graphSummary(panel.heading, graph))
        } else {
            panel.note?.let {
                Text(
                    it,
                    style = MuninnType.body,
                    color = LocalSplitsColors.current.textSoft,
                    modifier = Modifier.padding(top = Space.md),
                )
            }
        }
        GameList(panel.games, picking, open, footer, onGame, Modifier.weight(1f).padding(top = Space.readoutGap))
    }
}

@Composable
private fun GameList(
    games: List<PanelGame>,
    picking: Int?,
    open: String?,
    footer: ((hidden: Int) -> String)?,
    onGame: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottom = footer != null
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val hidden by remember(games) {
        derivedStateOf {
            val shown =
                list.layoutInfo.visibleItemsInfo.lastOrNull {
                    it.offset + it.size <=
                        list.layoutInfo.viewportEndOffset
                }
            games.size - ((shown?.index ?: -1) + 1)
        }
    }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f), state = list) {
            itemsIndexed(games, key = { _, game -> game.game }) { index, game ->
                GameItem(
                    game,
                    picked = index == picking,
                    open = game.game == open,
                    onClick = { onGame(game.game) },
                    modifier = if (index == 0 && !bottom) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
        footer?.let { Footer(it(hidden)) }
    }
    // The pick, else the open game, stays in view as either moves.
    val keep = picking ?: games.indexOfFirst { it.game == open }.takeIf { it >= 0 }
    if (keep != null) {
        LaunchedEffect(keep) {
            val inView =
                list.layoutInfo.visibleItemsInfo.any {
                    it.index == keep && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset
                }
            if (!inView) list.animateScrollToItem(keep)
        }
    }
    if (!bottom && games.isNotEmpty()) LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun GameItem(
    game: PanelGame,
    picked: Boolean,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    // Blue marks the current split: the game open on the top screen.
    val mark = LocalSplitsColors.current.focus
    SplitRowFrame(
        onClick = onClick,
        seam = false,
        highlighted = picked,
        modifier =
            modifier
                .fillMaxWidth()
                .height(Size.panelRow)
                .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(size.width, 0f), Size.seam.toPx()) },
    ) { _ ->
        Text(
            game.number.toString(),
            style = MuninnType.dataSmall,
            fontWeight = if (open) FontWeight.Bold else null,
            color = if (open) mark else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(Size.gameNumber),
        )
        Text(
            game.title,
            style = MuninnType.body,
            fontWeight = if (open) FontWeight.Bold else null,
            color = if (open) mark else Color.Unspecified,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = Space.md),
        )
        val delta = game.delta
        if (delta == null) {
            Text(
                stringResource(R.string.not_available),
                style = MuninnType.delta,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DeltaText(delta, best = game.best)
        }
    }
}

@Composable
private fun Footer(text: String) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .height(Size.legend)
            .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(size.width, 0f), Size.seam.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MuninnType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
