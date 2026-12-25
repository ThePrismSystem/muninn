package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.RELEASES_URL
import io.github.theprismsystem.muninn.app.ReadinessAction
import io.github.theprismsystem.muninn.app.RecordReadiness
import io.github.theprismsystem.muninn.app.SHIZUKU_URL
import io.github.theprismsystem.muninn.app.SentRow
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.StatusAction
import io.github.theprismsystem.muninn.app.canSendNow
import io.github.theprismsystem.muninn.app.catalogStatus
import io.github.theprismsystem.muninn.app.playerGone
import io.github.theprismsystem.muninn.app.readinessCopy
import io.github.theprismsystem.muninn.app.sentRows
import io.github.theprismsystem.muninn.app.unreadableRows
import io.github.theprismsystem.muninn.capture.complete
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.RunScoreWeights
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.ui.components.OutlineButton
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.components.seamBelow
import io.github.theprismsystem.muninn.ui.components.seamStart
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import java.time.ZoneId

/** The Record destination: sessions and the ones sent, the setup, or the session under way. */
@Composable
fun RecordScreen(
    state: SessionState,
    act: (SessionAction) -> Unit,
    zone: ZoneId,
    tools: CaptureTools,
) {
    val session = state.session
    val data = state.data
    val catalog = state.catalog
    val status = catalogStatus(state)
    val openLink = rememberOpenLink()
    // The temperature, battery and installed player can change while Muninn is away, as when
    // the owner installs the player or plays a run, so Record reads them again on every return.
    LifecycleResumeEffect(Unit) {
        act(SessionAction.ReadDevice)
        onPauseOrDispose {}
    }
    when {
        (session != null || state.setupOpen) && (status != null || data == null) ->
            Column {
                TitleRow(stringResource(R.string.record_title))
                status?.let {
                    StatusScreen(it, onAction = { action ->
                        if (action == StatusAction.RETRY) act(SessionAction.RetryCatalog) else openLink(RELEASES_URL)
                    })
                }
            }
        session != null && data != null && catalog != null ->
            Column {
                if (state.notSaved) IssueLine(stringResource(R.string.not_saved))
                SessionScreen(
                    session,
                    state,
                    catalog,
                    data.dataset.config.runScoreWeights,
                    act,
                )
            }
        state.setupOpen && catalog != null -> SetupScreen(state, catalog, act)
        else -> RecordHome(state, act, zone, tools)
    }
}

/** The screen for the step [session] is at. */
@Composable
private fun SessionScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    weights: RunScoreWeights,
    act: (SessionAction) -> Unit,
) {
    val recorded = session.entry == Entry.RECORDED
    if (session.playerGone(catalog)) {
        PlayerGoneScreen(session, state, catalog, act)
        return
    }
    when (val step = session.step) {
        is Step.Switch -> SwitchScreen(session, state, catalog, act)
        is Step.Playing ->
            if (recorded) {
                RunWaitScreen(session, state, catalog, act)
            } else {
                NumbersScreen(session, state, catalog, act)
            }
        is Step.Edit ->
            if (recorded) {
                AnswerScreen(
                    session,
                    state,
                    catalog,
                    act,
                )
            } else {
                NumbersScreen(session, state, catalog, act)
            }
        is Step.Captured ->
            if (step.capture.complete()) {
                AnswerScreen(session, state, catalog, act)
            } else {
                IncompleteScreen(session, step.capture, state, catalog, act)
            }
        Step.Done -> DoneScreen(session, catalog, weights, state.confirmingDiscard, act)
    }
}

/**
 * A Record screen's two columns: the work on the left and, past a seam, a fixed right column
 * that ends in the screen's one primary action.
 */
@Composable
internal fun RecordColumns(
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Row(modifier.fillMaxWidth().padding(top = Space.md, bottom = Space.md)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(end = Space.lg), content = left)
        Column(
            Modifier
                .width(Size.readoutColumn)
                .fillMaxHeight()
                .seamStart(seam)
                .padding(start = Space.lg),
            content = right,
        )
    }
}

@Composable
private fun RecordHome(
    state: SessionState,
    act: (SessionAction) -> Unit,
    zone: ZoneId,
    tools: CaptureTools,
) {
    val start = remember { FocusRequester() }
    val soft = LocalSplitsColors.current.textSoft
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rows =
        remember(state.sent, state.unreadable, state.data, zone) {
            sentRows(state.sent, state.data?.catalog, zone) + unreadableRows(state.unreadable)
        }
    Column {
        TitleRow(stringResource(R.string.record_title))
        RecordColumns(
            left = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).widthIn(max = Size.statusWidth),
                    verticalArrangement = Arrangement.spacedBy(Space.md),
                ) {
                    if (state.sessionSetAside) IssueLine(stringResource(R.string.session_set_aside))
                    Readiness(state.readiness, act, tools, start)
                    Spacer(Modifier.padding(top = Space.md))
                    SentList(rows, canSendNow(state), act)
                }
            },
            right = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Text(stringResource(R.string.typed_title), style = MuninnType.title)
                    Text(stringResource(R.string.typed_body), style = MuninnType.body, color = soft)
                    Text(stringResource(R.string.typed_weight), style = MuninnType.label, color = muted)
                    OutlineButton(
                        stringResource(R.string.start_typed),
                        onClick = { act(SessionAction.OpenSetup(Entry.TYPED)) },
                        modifier = Modifier.padding(top = Space.sm),
                    )
                }
            },
        )
    }
    LaunchedEffect(state.readiness) { start.requestFocus() }
}

/** The recording path: the first thing Record still needs and the button that fixes it, or the start. */
@Composable
private fun Readiness(
    readiness: RecordReadiness?,
    act: (SessionAction) -> Unit,
    tools: CaptureTools,
    focus: FocusRequester,
) {
    val openLink = rememberOpenLink()
    val soft = LocalSplitsColors.current.textSoft
    val copy = readinessCopy(readiness ?: RecordReadiness.READY)
    Text(copy.title, style = MuninnType.headline)
    if (readiness == null) {
        Text(stringResource(R.string.checking_shizuku), style = MuninnType.body, color = soft)
        return
    }
    Text(copy.body, style = MuninnType.body, color = soft)
    Row(
        Modifier.padding(top = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrimaryButton(
            copy.action,
            onClick = {
                when (copy.onAction) {
                    ReadinessAction.GET_SHIZUKU -> openLink(SHIZUKU_URL)
                    ReadinessAction.OPEN_SHIZUKU -> tools.openShizuku()
                    ReadinessAction.ALLOW_SHIZUKU -> tools.allowShizuku()
                    ReadinessAction.OPEN_OVERLAY_SETTING -> tools.openOverlaySetting()
                    ReadinessAction.START_SESSION -> {
                        tools.askForNotifications()
                        act(SessionAction.OpenSetup(Entry.RECORDED))
                    }
                }
            },
            modifier = Modifier.focusRequester(focus),
        )
        if (copy.checkAgain) {
            OutlineButton(
                stringResource(R.string.check_again),
                onClick = { act(SessionAction.ReadDevice) },
            )
        }
    }
    copy.note?.let { Text(it, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun SentList(
    rows: List<SentRow>,
    sendNow: Boolean,
    act: (SessionAction) -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = Size.titleRow), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.your_sessions), style = MuninnType.title, modifier = Modifier.weight(1f))
        if (sendNow) TonalButton(stringResource(R.string.send_now), onClick = { act(SessionAction.SendNow) })
    }
    if (rows.isEmpty()) {
        Text(
            stringResource(R.string.no_sessions),
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    rows.forEach { row ->
        SentLine(
            row,
            onDiscard = { act(SessionAction.DiscardSent(row.id)) },
            onResend = { act(SessionAction.ResendSent(row.id)) },
        )
    }
}

@Composable
private fun SentLine(
    row: SentRow,
    onDiscard: () -> Unit,
    onResend: () -> Unit,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.splitRow)
            .seamBelow(seam)
            .padding(vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.lineGap)) {
            Text(row.game, style = MuninnType.splitName)
            Text(row.detail, style = MuninnType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(row.status, style = MuninnType.label, color = LocalSplitsColors.current.textSoft)
        }
        if (row.canResend) {
            TonalButton(
                stringResource(R.string.send_again),
                onClick = onResend,
                modifier = Modifier.padding(start = Space.md),
            )
        }
        if (row.canDiscard) {
            TonalButton(
                stringResource(R.string.discard),
                onClick = onDiscard,
                modifier = Modifier.padding(start = Space.md),
            )
        }
    }
}

/** Throws the session away on a second press; the first turns the link into the question. */
@Composable
internal fun DiscardLink(
    label: String,
    confirming: Boolean,
    act: (SessionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextLink(
        if (confirming) stringResource(R.string.discard_again) else label,
        onClick = { act(if (confirming) SessionAction.Discard else SessionAction.AskDiscard) },
        modifier = modifier,
    )
}
