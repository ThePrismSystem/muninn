package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.driverCaption
import io.github.theprismsystem.muninn.app.focusStart
import io.github.theprismsystem.muninn.results.PlayerView
import io.github.theprismsystem.muninn.results.SplitRow
import io.github.theprismsystem.muninn.results.UnrankedRow
import io.github.theprismsystem.muninn.ui.components.DeltaText
import io.github.theprismsystem.muninn.ui.components.GlitchFlag
import io.github.theprismsystem.muninn.ui.components.PlayerTabs
import io.github.theprismsystem.muninn.ui.components.ReadoutColumn
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** One player's answer: the tabs, the splits against stock across two thirds, the readout in the right third. */
@Composable
fun PlayerScreen(
    view: PlayerView,
    groupLine: String,
    sample: Boolean,
    focusedDriver: String?,
    act: (Action) -> Unit,
    releaseUrl: (String) -> String?,
    openLink: (String) -> Unit,
    /**
     * Set when the published data is newer than this app can read, so the cached results are
     * out of date: "Get the update".
     */
    onUpdate: (() -> Unit)? = null,
) {
    Column {
        TitleRow(
            view.consoleName,
            context = groupLine,
            sample = sample,
            onTitle = { act(Action.ToConsoles) },
        ) { onUpdate?.let { TonalButton(stringResource(R.string.get_update), onClick = it) } }
        PlayerTabs(
            view.tabs,
            onSelect = { act(Action.SwitchPlayer(it)) },
            modifier = Modifier.padding(top = Space.titleGap),
        )
        Row(Modifier.padding(top = Space.playerRowPadding), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
            Splits(view, focusedDriver, act, releaseUrl, openLink, Modifier.weight(1f))
            ReadoutColumn(view.readout, openLink, Size.readoutColumn)
        }
    }
}

@Composable
private fun Splits(
    view: PlayerView,
    focusedDriver: String?,
    act: (Action) -> Unit,
    releaseUrl: (String) -> String?,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember(view.player) { FocusRequester() }
    val start = focusStart(view.splits.map { it.driver } + view.unranked.map { it.driver }, focusedDriver)
    // Focus leaving the rows for a tab, a link or the rail takes "A Release page" off the legend.
    Column(
        modifier
            .onFocusChanged { if (!it.hasFocus) act(Action.LeaveDrivers) }
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            view.meta,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Size.rowPadding, bottom = Space.sm),
        )
        view.splits.forEach { row ->
            SplitItem(row, act, openLink, if (row.driver == start) Modifier.focusRequester(first) else Modifier)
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
    if (start != null) LaunchedEffect(view.player) { first.requestFocus() }
}

@Composable
private fun SplitItem(
    row: SplitRow,
    act: (Action) -> Unit,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    SplitRowFrame(
        onClick = { row.releaseUrl?.let(openLink) },
        onFocused = { act(Action.FocusDriver(row.driver)) },
        modifier = modifier.heightIn(min = Size.splitRow),
        vertical = Space.xs,
    ) { focused ->
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(row.label, style = MuninnType.splitName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            row.flag?.let { GlitchFlag(it) }
            Text(
                driverCaption(row.devices, row.stock, row.maintainerTested, row.unverified),
                style = MuninnType.caption,
                color = if (focused) colors.textOnFocus else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DeltaText(row.delta, best = row.best, modifier = Modifier.padding(start = Space.md))
    }
}

/** A driver listed but not ranked: the whole row muted, with why. */
@Composable
internal fun UnrankedItem(
    row: UnrankedRow,
    act: (Action) -> Unit,
    releaseUrl: (String) -> String?,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SplitRowFrame(
        onClick = { releaseUrl(row.driver)?.let(openLink) },
        onFocused = { act(Action.FocusDriver(row.driver)) },
        modifier = modifier.heightIn(min = Size.splitRow),
        vertical = Space.xs,
    ) { focused ->
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.label,
                style = MuninnType.splitName,
                fontWeight = FontWeight.Normal,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                row.caption,
                style = MuninnType.caption,
                color = if (focused) LocalSplitsColors.current.textOnFocus else muted,
            )
            row.flag?.let { GlitchFlag(it) }
        }
        val delta = row.delta
        if (delta == null) {
            Text(
                stringResource(R.string.not_available),
                style = MuninnType.delta,
                fontWeight = FontWeight.Medium,
                color = muted,
                modifier = Modifier.padding(start = Space.md),
            )
        } else {
            DeltaText(delta, muted = true, modifier = Modifier.padding(start = Space.md))
        }
    }
}
