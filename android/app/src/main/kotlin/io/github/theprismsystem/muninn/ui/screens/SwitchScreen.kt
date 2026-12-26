package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.HELD_NOTE
import io.github.theprismsystem.muninn.app.SET_THOR_BACK
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.canRunAnyway
import io.github.theprismsystem.muninn.app.changeText
import io.github.theprismsystem.muninn.app.coolingText
import io.github.theprismsystem.muninn.app.currentIndex
import io.github.theprismsystem.muninn.app.driverCount
import io.github.theprismsystem.muninn.app.driverLabel
import io.github.theprismsystem.muninn.app.pollWhileResumed
import io.github.theprismsystem.muninn.app.runLines
import io.github.theprismsystem.muninn.app.stepsNote
import io.github.theprismsystem.muninn.app.stockNote
import io.github.theprismsystem.muninn.app.switchHeading
import io.github.theprismsystem.muninn.app.switchSteps
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.formatNumber
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.isCool
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.ReadoutNumber
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** How often the temperature is read again while the Thor cools between runs. */
private const val TEMP_POLL_MS = 5_000L
private const val TEMP_DIGITS = 1

/** Between runs: how to switch the player to the next driver, and the cooldown before it starts. */
@Composable
fun SwitchScreen(
    session: Session,
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val index = session.currentIndex()
    // A driver recorded again waits for the cooldown, the first one included.
    val first = index == 0 && (session.step as? Step.Switch)?.again != true
    val temp = state.tempC
    val cool = first || (temp != null && session.isCool(temp))
    val held = state.changes.isNotEmpty()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!cool) {
        // Only while Muninn is in front: the owner switches drivers with the player in front.
        LaunchedEffect(
            session.id,
            index,
        ) { pollWhileResumed(lifecycle, TEMP_POLL_MS) { act(SessionAction.ReadDevice) } }
    }
    Column {
        TitleRow(driverCount(session))
        RecordColumns(
            left = {
                FadingColumn(Modifier.weight(1f)) { SwitchSteps(session, catalog) }
                RunList(runLines(session, catalog), Modifier.padding(top = Space.md))
            },
            right = {
                // A recorded session opens the player from here; a typed one starts the run here.
                val player = catalog.playerOf(session.info.player).name.takeIf { session.entry == Entry.RECORDED }
                if (held) {
                    HeldRun(state.changes, state.confirmingDiscard, act)
                } else {
                    Cooldown(session, temp, first, cool, state.confirmingDiscard, act, player)
                }
            },
        )
    }
}

@Composable
private fun SwitchSteps(
    session: Session,
    catalog: Catalog,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(switchHeading(session, catalog), style = MuninnType.title)
    if ((session.step as? Step.Switch)?.again == true) {
        val player = catalog.playerOf(session.info.player).name
        Text(
            stringResource(R.string.switch_again_body, player, session.driverLabel(session.currentIndex(), catalog)),
            style = MuninnType.body,
            color = LocalSplitsColors.current.textSoft,
            modifier = Modifier.padding(top = Space.xs),
        )
        return
    }
    stockNote(session)?.let {
        Text(
            it,
            style = MuninnType.body,
            color = LocalSplitsColors.current.textSoft,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
    Column(Modifier.padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        switchSteps(session, catalog).forEachIndexed { number, step ->
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    "${number + 1}",
                    style = MuninnType.number,
                    color = muted,
                    modifier = Modifier.width(Size.stepNumber),
                )
                Text(step, style = MuninnType.body, modifier = Modifier.padding(start = Space.xs))
            }
        }
    }
    Text(
        stepsNote(session, catalog),
        style = MuninnType.caption,
        color = muted,
        modifier = Modifier.padding(top = Space.md),
    )
}

@Composable
private fun Cooldown(
    session: Session,
    temp: Double?,
    first: Boolean,
    cool: Boolean,
    confirming: Boolean,
    act: (SessionAction) -> Unit,
    /** The player's name in a recorded session, whose run starts in the player. */
    player: String?,
) {
    val ready = remember { FocusRequester() }
    val skip = remember { FocusRequester() }
    val soft = LocalSplitsColors.current.textSoft
    Column(Modifier.fillMaxHeight()) {
        FadingColumn(Modifier.weight(1f)) {
            Text(
                stringResource(if (cool) R.string.first_run_title else R.string.cooling_down),
                style = MuninnType.title,
            )
            if (!first) ReadoutNumber("${formatNumber(temp, TEMP_DIGITS)}°", best = false, key = "temperature")
            Text(
                when {
                    !cool -> coolingText(session)
                    player != null -> stringResource(R.string.switch_ready_body, player)
                    else -> stringResource(R.string.first_run_body)
                },
                style = MuninnType.body,
                color = soft,
                modifier = Modifier.padding(top = Space.readoutGap),
            )
        }
        Spacer(Modifier.padding(top = Space.md))
        PrimaryButton(
            when {
                !cool -> stringResource(R.string.ready_when_cool)
                player != null -> stringResource(R.string.open_player, player)
                else -> stringResource(R.string.start_run)
            },
            onClick = { act(SessionAction.Ready) },
            enabled = cool,
            modifier = Modifier.align(Alignment.CenterHorizontally).focusRequester(ready),
        )
        if (!cool) {
            TextLink(
                stringResource(R.string.skip_wait),
                onClick = { act(SessionAction.SkipWait) },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Space.sm).focusRequester(skip),
            )
        }
        DiscardLink(
            stringResource(R.string.discard_session),
            confirming,
            act,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
        )
    }
    LaunchedEffect(cool) { if (cool) ready.requestFocus() else skip.requestFocus() }
}

/**
 * A run held because a setting Muninn read at Start has moved: each change, and Check again,
 * which focus waits on. The run can start once they all match.
 */
@Composable
internal fun HeldRun(
    changes: List<SettingChange>,
    confirming: Boolean,
    act: (SessionAction) -> Unit,
) {
    val check = remember { FocusRequester() }
    Column(Modifier.fillMaxHeight()) {
        FadingColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Text(SET_THOR_BACK, style = MuninnType.title)
            changes.forEach { Text(changeText(it), style = MuninnType.body) }
            Text(HELD_NOTE, style = MuninnType.label, color = LocalSplitsColors.current.textSoft)
        }
        PrimaryButton(
            stringResource(R.string.check_again),
            onClick = { act(SessionAction.ReadDevice) },
            modifier = Modifier.padding(top = Space.md).focusRequester(check),
            wide = true,
        )
        // A setting Muninn can't read can't be set back, so the owner may vouch for it.
        if (canRunAnyway(changes)) {
            TextLink(
                stringResource(R.string.run_anyway),
                onClick = { act(SessionAction.RunAnyway) },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Space.sm),
            )
        }
        DiscardLink(
            stringResource(R.string.discard_session),
            confirming,
            act,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs),
        )
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) { check.requestFocus() }
    // Settings changed from the quick menu don't pause Muninn, so it reads them again itself.
    LaunchedEffect(Unit) { pollWhileResumed(lifecycle, TEMP_POLL_MS) { act(SessionAction.ReadDevice) } }
}
