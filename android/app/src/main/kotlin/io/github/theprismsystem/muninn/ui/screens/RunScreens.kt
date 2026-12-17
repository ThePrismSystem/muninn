package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.AnswerReadout
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.answerReadout
import io.github.theprismsystem.muninn.app.currentIndex
import io.github.theprismsystem.muninn.app.driverCount
import io.github.theprismsystem.muninn.app.driverLabel
import io.github.theprismsystem.muninn.app.incompleteCopy
import io.github.theprismsystem.muninn.app.playerGoneCopy
import io.github.theprismsystem.muninn.app.runLines
import io.github.theprismsystem.muninn.app.waitingCopy
import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.RecordedRun
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.OutlineButton
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.ReadoutNumber
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Space

/** A message on the left of a Record screen: its title, what to do, and the session's splits below. */
@Composable
private fun RunMessage(
    title: String,
    body: String,
    session: Session,
    catalog: Catalog,
) {
    Column(Modifier.fillMaxHeight()) {
        FadingColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Text(title, style = MuninnType.title)
            Text(body, style = MuninnType.body, color = LocalSplitsColors.current.textSoft)
        }
        RunList(runLines(session, catalog), Modifier.padding(top = Space.md))
    }
}

/** A recorded run armed or under way while the owner is back in Muninn. */
@Composable
fun RunWaitScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val open = remember { FocusRequester() }
    val player = catalog.playerOf(session.info.player).name
    val copy = waitingCopy(state.run, player)
    Column {
        TitleRow(driverCount(session))
        RecordColumns(
            left = { RunMessage(copy.title, copy.body, session, catalog) },
            right = {
                if (state.changes.isNotEmpty()) {
                    HeldRun(state.changes, state.confirmingDiscard, act)
                } else {
                    FadingColumn(Modifier.weight(1f)) {
                        Text(session.driverLabel(session.currentIndex(), catalog), style = MuninnType.title)
                    }
                    PrimaryButton(
                        stringResource(R.string.open_player, player),
                        onClick = { act(SessionAction.OpenPlayer) },
                        modifier = Modifier.padding(top = Space.md).focusRequester(open),
                        wide = true,
                    )
                    TextLink(
                        stringResource(R.string.back_to_steps),
                        onClick = { act(SessionAction.Back) },
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Space.sm),
                    )
                    DiscardLink(
                        stringResource(R.string.discard_session),
                        state.confirmingDiscard,
                        act,
                        Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
                    )
                }
            },
        )
    }
    LaunchedEffect(session.id, state.changes.isEmpty()) { if (state.changes.isEmpty()) open.requestFocus() }
}

/**
 * A recorded session whose player has left the catalog: nothing to open, so the one thing left
 * is to discard it, and focus waits there.
 */
@Composable
fun PlayerGoneScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val discard = remember { FocusRequester() }
    val copy = playerGoneCopy(catalog.playerOf(session.info.player).name)
    Column {
        TitleRow(driverCount(session))
        RecordColumns(
            left = { RunMessage(copy.title, copy.body, session, catalog) },
            right = {
                FadingColumn(Modifier.weight(1f)) {
                    Text(session.driverLabel(session.currentIndex(), catalog), style = MuninnType.title)
                }
                DiscardLink(
                    stringResource(R.string.discard_session),
                    state.confirmingDiscard,
                    act,
                    Modifier.align(Alignment.CenterHorizontally).padding(top = Space.md).focusRequester(discard),
                )
            },
        )
    }
    LaunchedEffect(session.id) { discard.requestFocus() }
}

/** "How did it look?" for a capture that covers the minute, or for a recorded run's answer being changed. */
@Composable
fun AnswerScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val index = session.currentIndex()
    val editing = session.step is Step.Edit
    val saved = session.runs.getOrNull(index) as? RecordedRun
    val frames = (session.step as? Step.Captured)?.capture?.frameTimesNs ?: saved?.frameTimesNs.orEmpty()
    val readout = remember(session.id, index, frames.size) { answerReadout(frames, session.info.targetFps) }
    var glitches by rememberSaveable(session.id, index) { mutableStateOf(saved?.glitches?.takeIf { editing }) }
    val driver = session.driverLabel(index, catalog)
    val question = remember { FocusRequester() }
    Column {
        TitleRow(if (editing) stringResource(R.string.changing_answer) else driverCount(session))
        RecordColumns(
            left = {
                FadingColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Text(stringResource(R.string.how_did_driver_look, driver), style = MuninnType.title)
                        Text(
                            stringResource(R.string.answer_body),
                            style = MuninnType.body,
                            color = LocalSplitsColors.current.textSoft,
                        )
                    }
                    GlitchCards(glitches, question) { glitches = it }
                }
            },
            right = {
                FadingColumn(Modifier.weight(1f)) { Measured(readout, "recorded-$index") }
                PrimaryButton(
                    stringResource(R.string.save_answer),
                    onClick = { glitches?.let { act(SessionAction.Answer(it)) } },
                    enabled = glitches != null,
                    modifier = Modifier.padding(top = Space.md),
                    wide = true,
                )
                if (!editing) {
                    DiscardLink(
                        stringResource(R.string.discard_session),
                        state.confirmingDiscard,
                        act,
                        Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
                    )
                }
            },
        )
    }
    LaunchedEffect(session.id, index) { question.requestFocus() }
}

/** What a recorded run measured: its average as the readout, then its 1% low and frame count. */
@Composable
private fun Measured(
    readout: AnswerReadout,
    key: String,
) {
    ReadoutNumber(readout.average, best = false, key = key)
    Text(
        stringResource(R.string.answer_readout),
        style = MuninnType.body,
        color = LocalSplitsColors.current.textSoft,
        modifier = Modifier.padding(top = Space.readoutGap),
    )
    Text(readout.low, style = MuninnType.dataSmall, modifier = Modifier.padding(top = Space.md))
    Text(
        readout.frames,
        style = MuninnType.caption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Space.xs),
    )
}

/** A capture that can't be measured: why, how much of the minute it got, and what to do. */
@Composable
fun IncompleteScreen(
    session: Session,
    capture: RunCapture,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val again = remember { FocusRequester() }
    val copy = incompleteCopy(capture, session.driverLabel(session.currentIndex(), catalog))
    Column {
        TitleRow(driverCount(session))
        RecordColumns(
            left = { RunMessage(copy.title, copy.body, session, catalog) },
            right = {
                FadingColumn(Modifier.weight(1f)) {
                    ReadoutNumber(copy.recorded, best = false, key = "incomplete-${session.currentIndex()}")
                    Text(
                        stringResource(R.string.incomplete_readout),
                        style = MuninnType.body,
                        color = LocalSplitsColors.current.textSoft,
                        modifier = Modifier.padding(top = Space.readoutGap),
                    )
                }
                PrimaryButton(
                    stringResource(R.string.record_again),
                    onClick = { act(SessionAction.Again) },
                    modifier = Modifier.padding(top = Space.md).focusRequester(again),
                    wide = true,
                )
                OutlineButton(
                    stringResource(R.string.it_crashed),
                    onClick = { act(SessionAction.Crashed) },
                    modifier = Modifier.padding(top = Space.xs),
                    wide = true,
                )
                DiscardLink(
                    stringResource(R.string.discard_session),
                    state.confirmingDiscard,
                    act,
                    Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
                )
            },
        )
    }
    LaunchedEffect(session.id, capture) { again.requestFocus() }
}
