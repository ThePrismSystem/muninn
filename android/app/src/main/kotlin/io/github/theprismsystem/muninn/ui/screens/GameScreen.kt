package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.driverCaption
import io.github.theprismsystem.muninn.app.focusStart
import io.github.theprismsystem.muninn.results.GameDriverRow
import io.github.theprismsystem.muninn.results.GameView
import io.github.theprismsystem.muninn.ui.components.DeltaText
import io.github.theprismsystem.muninn.ui.components.GlitchFlag
import io.github.theprismsystem.muninn.ui.components.ReadoutColumn
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

// The comp's column shares: driver 40%, three measures at 14%, the lead at 18%.
private const val DRIVER_SHARE = 0.40f
private const val MEASURE_SHARE = 0.14f
private const val LEAD_SHARE = 0.18f

/** One game on one player: every driver's frame rates and lead, and the game's own answer. */
@Composable
fun GameScreen(
    view: GameView,
    sample: Boolean,
    focusedDriver: String?,
    act: (Action) -> Unit,
    releaseUrl: (String) -> String?,
    openLink: (String) -> Unit,
    /** Null when no other player has the game. */
    onCompare: (() -> Unit)?,
) {
    Column {
        Breadcrumb(view.breadcrumb, sample)
        Row(
            Modifier.padding(top = Space.titleGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Text(
                view.title,
                style = MuninnType.headline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            onCompare?.let { TonalButton(stringResource(R.string.compare_players), onClick = it) }
        }
        Text(
            view.meta,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.titleGap),
        )
        Row(Modifier.padding(top = Space.playerRowPadding), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
            DriverTable(view, focusedDriver, act, releaseUrl, openLink, Modifier.weight(1f))
            ReadoutColumn(view.readout, openLink, Size.gameReadoutColumn)
        }
    }
}

@Composable
private fun DriverTable(
    view: GameView,
    focusedDriver: String?,
    act: (Action) -> Unit,
    releaseUrl: (String) -> String?,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember(view.game) { FocusRequester() }
    val start = focusStart(view.rows.map { it.driver } + view.unranked.map { it.driver }, focusedDriver)
    // Focus leaving the rows for a tab, a link or the rail takes "A Release page" off the legend.
    Column(
        modifier
            .onFocusChanged { if (!it.hasFocus) act(Action.LeaveDrivers) }
            .verticalScroll(rememberScrollState()),
    ) {
        if (view.rows.isNotEmpty()) TableHeader()
        view.rows.forEach { row ->
            GameRowItem(row, act, openLink, if (row.driver == start) Modifier.focusRequester(first) else Modifier)
        }
        view.unranked.forEach { row ->
            UnrankedItem(
                row,
                act,
                releaseUrl,
                openLink,
                if (row.driver ==
                    start
                ) {
                    Modifier.focusRequester(first)
                } else {
                    Modifier
                },
            )
        }
    }
    if (start != null) LaunchedEffect(view.game) { first.requestFocus() }
}

@Composable
private fun TableHeader() {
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
        Text(stringResource(R.string.column_driver), style = style, modifier = Modifier.weight(DRIVER_SHARE))
        Measure(stringResource(R.string.column_average), style, maxLines = 2)
        Measure(stringResource(R.string.column_low), style, maxLines = 2)
        Measure(stringResource(R.string.column_stutters), style, maxLines = 2)
        Text(
            stringResource(R.string.column_vs_stock),
            style = style,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(LEAD_SHARE),
        )
    }
}

@Composable
private fun RowScope.Measure(
    text: String,
    style: TextStyle,
    maxLines: Int = 1,
) {
    Text(text, style = style, textAlign = TextAlign.End, maxLines = maxLines, modifier = Modifier.weight(MEASURE_SHARE))
}

@Composable
private fun GameRowItem(
    row: GameDriverRow,
    act: (Action) -> Unit,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SplitRowFrame(
        onClick = { row.releaseUrl?.let(openLink) },
        onFocused = { act(Action.FocusDriver(row.driver)) },
        vertical = Space.md,
        modifier = modifier,
    ) { focused ->
        Column(Modifier.weight(DRIVER_SHARE), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(row.label, style = MuninnType.body.copy(fontWeight = MuninnType.splitName.fontWeight), maxLines = 2)
            Text(
                listOfNotNull(
                    driverCaption(row.devices, row.stock, row.maintainerTested, row.unverified),
                    row.minorGlitches,
                ).joinToString(" · "),
                style = MuninnType.caption,
                color = if (focused) LocalSplitsColors.current.textOnFocus else muted,
            )
            if (row.flagged) GlitchFlag(stringResource(R.string.flag_breaks_game))
        }
        Measure(row.averageFps, MuninnType.number)
        Measure(row.onePercentLowFps, MuninnType.number)
        Measure(row.stuttersPerMinute, MuninnType.number)
        Box(
            Modifier.weight(LEAD_SHARE).padding(start = Space.sm),
            contentAlignment = Alignment.CenterEnd,
        ) { DeltaText(row.delta, best = row.best, fit = true) }
    }
}
