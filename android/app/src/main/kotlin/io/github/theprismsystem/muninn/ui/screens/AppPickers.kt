package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.REQUESTS_URL
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.session.RequestedApp
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.otherApps
import io.github.theprismsystem.muninn.session.playableConsoles
import io.github.theprismsystem.muninn.session.withApp
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.TextLink
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/**
 * The installed apps that can load a driver and aren't in the catalog. Muninn looks again each
 * time it opens, and keeps the last list up meanwhile. Focus lands once there is something to pick.
 */
@Composable
internal fun AppPicker(
    apps: List<RequestedApp>?,
    setup: Setup,
    catalog: Catalog,
    onLook: () -> Unit,
    onPick: (RequestedApp) -> Unit,
) {
    val first = remember { FocusRequester() }
    val openLink = rememberOpenLink()
    val listed = remember(apps, catalog) { apps?.let { otherApps(it, catalog) } }
    LaunchedEffect(Unit) { onLook() }
    PickerTitle(stringResource(R.string.choose_app))
    if (listed == null) {
        Text(
            stringResource(R.string.looking_for_apps),
            style = MuninnType.body,
            color = LocalSplitsColors.current.textSoft,
        )
        return
    }
    FadingColumn {
        listed.forEachIndexed { index, app ->
            key(app.packageName) {
                PickRow(
                    app.name,
                    app.packageName,
                    chosen = setup.app?.packageName == app.packageName,
                    onClick = { onPick(app) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
        AppNote(none = listed.isEmpty())
        TextLink(
            stringResource(R.string.ask_on_github),
            onClick = { openLink(REQUESTS_URL) },
            modifier =
                Modifier
                    .padding(top = Space.xs, bottom = Space.sm)
                    .then(if (listed.isEmpty()) Modifier.focusRequester(first) else Modifier),
        )
    }
    LaunchedEffect(listed.isEmpty()) { first.requestFocus() }
}

/** What the list holds and who to ask about the rest; the only text there is when it's empty. */
@Composable
private fun AppNote(none: Boolean) {
    val soft = LocalSplitsColors.current.textSoft
    Text(
        stringResource(if (none) R.string.no_other_apps else R.string.other_apps_note),
        style = if (none) MuninnType.body else MuninnType.label,
        color = if (none) soft else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Space.md).widthIn(max = Size.noteWidth),
    )
}

/** The console the app runs, which decides the games to pick from. */
@Composable
internal fun AppConsolePicker(
    app: RequestedApp,
    setup: Setup,
    catalog: Catalog,
    edit: EditSetup,
    onDone: () -> Unit,
) {
    PickList(stringResource(R.string.choose_console), Picker.AppConsole(app)) { first ->
        playableConsoles(catalog).forEachIndexed { index, console ->
            PickRow(
                console.name,
                null,
                chosen = setup.app?.packageName == app.packageName && setup.console == console.id,
                onClick = {
                    edit { it.withApp(app, console.id) }
                    onDone()
                },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}
