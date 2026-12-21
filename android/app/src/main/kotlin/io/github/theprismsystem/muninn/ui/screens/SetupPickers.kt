package io.github.theprismsystem.muninn.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.PickerFocus
import io.github.theprismsystem.muninn.app.PlayedGames
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.driverGroups
import io.github.theprismsystem.muninn.app.pickerFocus
import io.github.theprismsystem.muninn.app.yourGameRows
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.plural
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.driverId
import io.github.theprismsystem.muninn.session.playerChoices
import io.github.theprismsystem.muninn.session.searchGames
import io.github.theprismsystem.muninn.session.toggle
import io.github.theprismsystem.muninn.session.withPlayer
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.SearchField
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

@Composable
internal fun SetupPicker(
    picker: Picker,
    state: SessionState,
    catalog: Catalog,
    onPicker: (Picker?) -> Unit,
    edit: EditSetup,
    onFindApps: () -> Unit,
    modifier: Modifier,
) {
    BackHandler { onPicker(picker.back()) }
    val setup = state.setup
    Column(modifier.fillMaxWidth()) {
        when (picker) {
            Picker.Player ->
                PlayerPicker(setup, catalog, edit, onOther = { onPicker(Picker.Apps) }, onDone = { onPicker(null) })
            Picker.Apps ->
                AppPicker(state.apps, setup, catalog, onFindApps, onPick = { onPicker(Picker.AppConsole(it)) })
            is Picker.AppConsole -> AppConsolePicker(picker.app, setup, catalog, edit, onDone = { onPicker(null) })
            Picker.Game ->
                GamePicker(setup, state.played, catalog, onPick = { game ->
                    edit { it.copy(game = game) }
                    onPicker(null)
                })
            Picker.Sources -> {
                val groups = state.model?.let { driverGroups(catalog, it.gpuGroup) }.orEmpty()
                PickList(stringResource(R.string.add_a_driver), picker) { first ->
                    groups.forEachIndexed { index, group ->
                        PickRow(
                            group.name,
                            plural(group.choices.size, "release"),
                            chosen = false,
                            onClick = { onPicker(Picker.Releases(group)) },
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
            }
            is Picker.Releases ->
                PickList(picker.group.name, picker) { first ->
                    picker.group.choices.forEachIndexed { index, choice ->
                        PickRow(
                            choice.label,
                            null,
                            chosen = setup.drivers.any { driverId(it) == driverId(choice.ref) },
                            onClick = { edit { it.toggle(choice.ref) } },
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
        }
    }
}

@Composable
private fun PlayerPicker(
    setup: Setup,
    catalog: Catalog,
    edit: EditSetup,
    onOther: () -> Unit,
    onDone: () -> Unit,
) {
    PickList(stringResource(R.string.choose_player), Picker.Player) { first ->
        playerChoices(catalog).forEachIndexed { index, choice ->
            PickRow(
                "${choice.console.name} · ${choice.player.name}",
                null,
                chosen = setup.player == choice.player.id && setup.console == choice.console.id,
                onClick = {
                    edit { it.withPlayer(choice) }
                    onDone()
                },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
        PickRow(
            stringResource(R.string.other_app),
            stringResource(R.string.not_in_this_list),
            chosen = setup.app != null,
            onClick = onOther,
        )
    }
}

/**
 * The game search, with the owner's games in the player first while nothing is typed. Focus starts
 * on the first of them, so Up reaches the search; when the read lands after the picker opened, focus
 * follows it only from an empty search field.
 */
@Composable
private fun GamePicker(
    setup: Setup,
    played: PlayedGames?,
    catalog: Catalog,
    onPick: (String) -> Unit,
) {
    val console = setup.console ?: return
    if (catalog.players.none { it.id == setup.player }) return
    val query = rememberTextFieldState()
    val search = remember { FocusRequester() }
    val firstOfYours = remember { FocusRequester() }
    var onSearch by remember { mutableStateOf(false) }
    var placed by remember { mutableStateOf(false) }
    val typed = query.text.toString()
    val games = remember(catalog, console, typed) { searchGames(catalog, console, typed) }
    val yours = remember(played, setup.player, console, catalog) { yourGameRows(played, setup, catalog) }
    PickerTitle(stringResource(R.string.choose_game))
    SearchField(
        query,
        stringResource(R.string.search_games),
        Modifier
            .fillMaxWidth()
            .padding(bottom = Space.sm)
            .focusRequester(search)
            .onFocusChanged { onSearch = it.hasFocus },
    )
    FadingColumn {
        if (yours.isNotEmpty() && typed.isBlank()) {
            GroupLabel(stringResource(R.string.your_games), Modifier.padding(bottom = Space.xs))
            yours.forEachIndexed { index, game ->
                PickRow(
                    game.title,
                    null,
                    chosen = setup.game == game.id,
                    onClick = { onPick(game.id) },
                    modifier = if (index == 0) Modifier.focusRequester(firstOfYours) else Modifier,
                )
            }
            GroupLabel(stringResource(R.string.all_games), Modifier.padding(top = Space.lg, bottom = Space.xs))
        }
        games.forEach { game ->
            PickRow(game.title, null, chosen = setup.game == game.id, onClick = { onPick(game.id) })
        }
    }
    LaunchedEffect(yours.isNotEmpty()) {
        when (pickerFocus(first = !placed, yours = yours.isNotEmpty() && query.text.isEmpty(), onSearch = onSearch)) {
            PickerFocus.YOURS -> firstOfYours.requestFocus()
            PickerFocus.SEARCH -> search.requestFocus()
            null -> Unit
        }
        placed = true
    }
}

/** Names a group of pick rows: muted label, sentence case. */
@Composable
private fun GroupLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, style = MuninnType.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
internal fun PickerTitle(text: String) {
    Text(text, style = MuninnType.title, modifier = Modifier.padding(bottom = Space.sm))
}

/** A picker's title over its rows; the first row takes focus when the picker opens. */
@Composable
internal fun PickList(
    title: String,
    key: Picker,
    rows: @Composable (first: FocusRequester) -> Unit,
) {
    val first = remember(key) { FocusRequester() }
    PickerTitle(title)
    FadingColumn { rows(first) }
    LaunchedEffect(key) { first.requestFocus() }
}

/** A row to pick: its name, and a detail at the right that moves under the name when both don't fit. */
@Composable
internal fun PickRow(
    title: String,
    detail: String?,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    SplitRowFrame(onClick, modifier.fillMaxWidth().heightIn(min = Size.compactRow), vertical = Space.xs) { focused ->
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MuninnType.body,
                fontWeight = if (chosen) FontWeight.Bold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = Space.md),
            )
            detail?.let {
                Text(
                    it,
                    style = MuninnType.caption,
                    color = if (focused) colors.textOnFocus else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (chosen) {
            Icon(
                MuninnIcons.check,
                contentDescription = null,
                modifier = Modifier.padding(start = Space.md).size(Size.buttonIcon + Space.xs),
            )
        }
    }
}
