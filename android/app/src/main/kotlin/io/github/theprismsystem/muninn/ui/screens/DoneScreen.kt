package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.PRIVACY_URL
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.doneContext
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.RunScoreWeights
import io.github.theprismsystem.muninn.results.SessionSummary
import io.github.theprismsystem.muninn.results.SummaryRow
import io.github.theprismsystem.muninn.results.Trend
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.results.sessionSummary
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.canChangeAnswer
import io.github.theprismsystem.muninn.ui.components.DeltaText
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.GlitchFlag
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.ReadoutNumber
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.components.seamBelow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

// The table's columns: the driver, the two numbers, how it looked (room for a two-line flag) and the lead.
private const val DRIVER = 0.32f
private const val NUMBER = 0.12f
private const val LOOKED = 0.24f
private const val LEAD = 0.20f
private const val FLAG_LINES = 2
private const val FINE = "Fine"

/** The session's runs best first, the fastest driver's lead, and Submit or Discard. */
@Composable
fun DoneScreen(
    session: Session,
    catalog: Catalog,
    weights: RunScoreWeights,
    confirming: Boolean,
    act: (SessionAction) -> Unit,
) {
    val summary = remember(session, catalog, weights) { sessionSummary(session, catalog, weights) }
    val player = catalog.playerOf(session.info.player).name
    Column {
        TitleRow(stringResource(R.string.session_complete), context = doneContext(session, catalog))
        RecordColumns(
            left = {
                SummaryHeader(summary.reference)
                FadingColumn(Modifier.weight(1f)) {
                    summary.rows.forEach { row ->
                        // Gold marks a lead; stock, or a driver even with it, stays chalk.
                        val best = row.label == summary.best && row.delta?.trend == Trend.AHEAD
                        // A recorded run that crashed keeps its answer, so its row changes nothing.
                        SummaryLine(row, best = best, onClick = {
                            if (session.canChangeAnswer(row.index)) act(SessionAction.ChangeAnswer(row.index))
                        })
                    }
                    SessionNotes(session, player)
                }
            },
            right = {
                Verdict(summary, session, player, confirming, act)
            },
        )
    }
}

/** What submitting sends and shows, under the runs, with the full list a link away. */
@Composable
private fun SessionNotes(
    session: Session,
    player: String,
) {
    val typed = session.entry == Entry.TYPED
    val openLink = rememberOpenLink()
    Column(
        // Nothing under the link, so focusing it scrolls to the end and clears the fade.
        Modifier
            .padding(start = Size.rowPadding, top = Space.md, end = Size.rowPadding)
            .widthIn(max = Size.noteWidth),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        if (typed) NoteText(stringResource(R.string.typed_weight))
        NoteText(stringResource(if (typed) R.string.privacy_line_typed else R.string.privacy_line_recorded))
        if (session.info.app != null) NoteText(stringResource(R.string.app_posted, player))
        TextLink(stringResource(R.string.what_muninn_sends), onClick = { openLink(PRIVACY_URL) })
    }
}

@Composable
private fun NoteText(text: String) {
    Text(text, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowScope.Cell(
    weight: Float,
    end: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.weight(weight),
        contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart,
    ) { content() }
}

@Composable
private fun HeaderText(text: String) {
    Text(
        text,
        style = MuninnType.caption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
    )
}

@Composable
private fun SummaryHeader(reference: String) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .seamBelow(seam)
            .padding(horizontal = Size.rowPadding, vertical = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Cell(DRIVER, end = false) { HeaderText(stringResource(R.string.driver_column)) }
        Cell(NUMBER) { HeaderText(stringResource(R.string.avg_fps_column)) }
        Cell(NUMBER) { HeaderText(stringResource(R.string.low_column)) }
        Cell(LOOKED, end = false) { HeaderText(stringResource(R.string.looked_column)) }
        Cell(LEAD) { HeaderText(reference) }
    }
}

@Composable
private fun SummaryLine(
    row: SummaryRow,
    best: Boolean,
    onClick: () -> Unit,
) {
    SplitRowFrame(onClick, Modifier.fillMaxWidth().heightIn(min = Size.splitRow), vertical = Space.sm) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cell(DRIVER, end = false) {
                Text(row.label, style = MuninnType.splitName, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Cell(NUMBER) { Text(row.average, style = MuninnType.number) }
            Cell(NUMBER) { Text(row.low, style = MuninnType.number) }
            Cell(LOOKED, end = false) {
                if (row.looked ==
                    FINE
                ) {
                    Text(row.looked, style = MuninnType.label)
                } else {
                    GlitchFlag(row.looked, maxLines = FLAG_LINES)
                }
            }
            Cell(LEAD) {
                row.delta?.let { DeltaText(it, best = best, fit = true) }
                    ?: Text("n/a", style = MuninnType.number, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Verdict(
    summary: SessionSummary,
    session: Session,
    player: String,
    confirming: Boolean,
    act: (SessionAction) -> Unit,
) {
    val submit = remember { FocusRequester() }
    Column(Modifier.fillMaxHeight()) {
        FadingColumn(Modifier.weight(1f)) {
            summary.best?.let { Text(stringResource(R.string.was_fastest, it), style = MuninnType.title) }
            summary.lead?.let { ReadoutNumber(it.text, best = it.trend == Trend.AHEAD, key = it.text) }
            Text(
                stringResource(
                    if (session.info.app ==
                        null
                    ) {
                        R.string.counts_toward
                    } else {
                        R.string.waits_for_app
                    },
                    player,
                ),
                style = MuninnType.body,
                color = LocalSplitsColors.current.textSoft,
                modifier = Modifier.padding(top = Space.readoutGap),
            )
        }
        PrimaryButton(
            stringResource(R.string.submit_session),
            onClick = { act(SessionAction.Submit) },
            modifier = Modifier.padding(top = Space.md).focusRequester(submit),
            wide = true,
        )
        DiscardLink(
            stringResource(R.string.discard),
            confirming,
            act,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
        )
    }
    LaunchedEffect(Unit) { submit.requestFocus() }
}
