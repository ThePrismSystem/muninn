package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.DATA_PAGE_URL
import io.github.theprismsystem.muninn.app.DataView
import io.github.theprismsystem.muninn.app.DeviceChoice
import io.github.theprismsystem.muninn.ui.components.ChoiceCard
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.Segmented
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** "Which Thor is this?": one card per GPU group, the current one focused and checked. */
@Composable
fun DeviceScreen(
    choices: List<DeviceChoice>,
    act: (Action) -> Unit,
) {
    val current = remember { FocusRequester() }
    Column {
        Column(
            Modifier.widthIn(max = Size.statusWidth),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Text(stringResource(R.string.which_thor), style = MuninnType.headline)
            Text(
                stringResource(R.string.device_sentence),
                style = MuninnType.body,
                color = LocalSplitsColors.current.textSoft,
            )
            choices.forEach { choice ->
                ChoiceCard(
                    choice.title,
                    choice.detail,
                    chosen = choice.current,
                    onClick = { act(Action.ChooseGroup(choice.group)) },
                    modifier =
                        Modifier
                            .width(
                                Size.choiceCardWidth,
                            ).then(if (choice.current) Modifier.focusRequester(current) else Modifier),
                )
            }
        }
    }
    LaunchedEffect(Unit) { current.requestFocus() }
}

/** When the results were built and last checked, "Check now", the license, and in debug builds Sample or Live. */
@Composable
fun DataScreen(
    view: DataView,
    useSample: Boolean,
    act: (Action) -> Unit,
    openLink: (String) -> Unit,
    /** Opens Debug info; null in release builds, which don't have it. */
    onDebug: (() -> Unit)? = null,
) {
    val first = remember { FocusRequester() }
    val soft = LocalSplitsColors.current.textSoft
    Column {
        TitleRow(stringResource(R.string.data_title))
        Column(
            Modifier.padding(top = Space.section).widthIn(max = Size.statusWidth),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            view.updated?.let { Text(it, style = MuninnType.title) }
            Text(view.checked, style = MuninnType.body, color = soft)
            view.failure?.let { Text(it, style = MuninnType.body) }
            if (view.canCheck) {
                PrimaryButton(stringResource(R.string.check_now), onClick = {
                    act(Action.Refresh)
                }, modifier = Modifier.focusRequester(first))
            }
            Spacer(Modifier.height(Space.sm))
            Text(
                stringResource(R.string.license_line),
                style = MuninnType.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextLink(
                stringResource(R.string.data_page_link),
                onClick = { openLink(DATA_PAGE_URL) },
                modifier = if (view.canCheck) Modifier else Modifier.focusRequester(first),
            )
            Spacer(Modifier.height(Space.sm))
            if (view.canUseSample) {
                Text(
                    stringResource(R.string.data_source),
                    style = MuninnType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(
                    listOf(stringResource(R.string.sample), stringResource(R.string.live)),
                    selected = if (useSample) 0 else 1,
                    onSelect = { act(Action.UseSample(it == 0)) },
                )
            }
            onDebug?.let {
                Spacer(Modifier.height(Space.sm))
                TonalButton(stringResource(R.string.debug_info), onClick = it)
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}
