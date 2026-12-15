package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import io.github.theprismsystem.muninn.app.GLITCH_CHOICES
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.currentIndex
import io.github.theprismsystem.muninn.app.driverCount
import io.github.theprismsystem.muninn.app.driverLabel
import io.github.theprismsystem.muninn.app.numbersIssueText
import io.github.theprismsystem.muninn.app.plainNumber
import io.github.theprismsystem.muninn.app.runLines
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.NumbersIssue
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.TypedRun
import io.github.theprismsystem.muninn.ui.components.ChoiceCard
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.NumberField
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Space

private const val CARDS_PER_ROW = 2

/** After a run, or when changing an answer: the overlay's numbers and how the run looked. */
@Composable
fun NumbersScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val index = session.currentIndex()
    val run = session.runs.getOrNull(index) as? TypedRun
    val average = rememberTextFieldState(run?.averageFps?.let(::plainNumber).orEmpty())
    val low = rememberTextFieldState(run?.onePercentLowFps?.let(::plainNumber).orEmpty())
    var glitches by rememberSaveable(session.id, index) { mutableStateOf(run?.glitches) }
    val first = remember { FocusRequester() }
    val editing = session.step is Step.Edit
    val issues = state.numbersIssues
    Column {
        TitleRow(if (editing) stringResource(R.string.changing_answer) else driverCount(session))
        RecordColumns(
            left = {
                FadingColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    Text(session.driverLabel(index, catalog), style = MuninnType.title)
                    Text(
                        if (editing) {
                            stringResource(R.string.editing_body)
                        } else {
                            stringResource(R.string.playing_body, catalog.playerOf(session.info.player).name)
                        },
                        style = MuninnType.body,
                        color = LocalSplitsColors.current.textSoft,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                        NumberField(stringResource(R.string.average_fps), average, Modifier.focusRequester(first))
                        NumberField(stringResource(R.string.one_percent_low), low)
                    }
                    issues.filter { it != NumbersIssue.PickGlitches }.forEach { IssueLine(numbersIssueText(it)) }
                    Text(
                        stringResource(R.string.how_did_it_look),
                        style = MuninnType.title,
                        modifier = Modifier.padding(top = Space.sm),
                    )
                    if (NumbersIssue.PickGlitches in issues) IssueLine(numbersIssueText(NumbersIssue.PickGlitches))
                    GlitchCards(glitches) { glitches = it }
                }
            },
            right = {
                FadingColumn(Modifier.weight(1f)) { RunList(runLines(session, catalog)) }
                PrimaryButton(
                    stringResource(R.string.save_numbers),
                    onClick = { act(SessionAction.Save(average.text.toString(), low.text.toString(), glitches)) },
                    modifier = Modifier.padding(top = Space.md),
                    wide = true,
                )
                if (session.step is Step.Playing) {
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
    LaunchedEffect(session.id, index) { first.requestFocus() }
}

@Composable
internal fun IssueLine(text: String) {
    Text(text, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurface)
}

/** The four answers to "How did it look?", two to a row, the same height side by side. */
@Composable
internal fun GlitchCards(
    chosen: Glitches?,
    /** Attached to the first card, for a screen that opens on the question. */
    first: FocusRequester? = null,
    onChoose: (Glitches) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        GLITCH_CHOICES.chunked(CARDS_PER_ROW).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                pair.forEach { choice ->
                    ChoiceCard(
                        choice.title,
                        choice.detail,
                        chosen = chosen == choice.answer,
                        onClick = { onChoose(choice.answer) },
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(
                                    if (first != null && choice == GLITCH_CHOICES.first()) {
                                        Modifier.focusRequester(first)
                                    } else {
                                        Modifier
                                    },
                                ),
                    )
                }
            }
        }
    }
}
