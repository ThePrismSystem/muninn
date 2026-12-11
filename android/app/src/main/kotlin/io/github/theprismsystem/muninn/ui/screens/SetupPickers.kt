package io.github.theprismsystem.muninn.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.driverGroups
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
    edit: (Setup) -> Unit,
    modifier: Modifier,
) {
    BackHandler { onPicker(if (picker is Picker.Releases) Picker.Sources else null) }
    val setup = state.setup
    Column(modifier.fillMaxWidth()) {
        when (picker) {
            Picker.Player -> PlayerPicker(setup, catalog, edit, onDone = { onPicker(null) })
            Picker.Game ->
                GamePicker(setup, catalog, onPick = { game ->
                    edit(setup.copy(game = game))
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
                            onClick = { edit(setup.toggle(choice.ref)) },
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
    edit: (Setup) -> Unit,
    onDone: () -> Unit,
) {
    PickList(stringResource(R.string.choose_player), Picker.Player) { first ->
        playerChoices(catalog).forEachIndexed { index, choice ->
            PickRow(
                "${choice.console.name} · ${choice.player.name}",
                null,
                chosen = setup.player == choice.player.id && setup.console == choice.console.id,
                onClick = {
                    edit(setup.withPlayer(choice))
                    onDone()
                },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

@Composable
private fun GamePicker(
    setup: Setup,
    catalog: Catalog,
    onPick: (String) -> Unit,
) {
    val console = setup.console ?: return
    val player = catalog.players.find { it.id == setup.player } ?: return
    val query = rememberTextFieldState()
    val search = remember { FocusRequester() }
    val typed = query.text.toString()
    val games = remember(catalog, console, player, typed) { searchGames(catalog, console, player, typed) }
    PickerTitle(stringResource(R.string.choose_game))
    SearchField(
        query,
        stringResource(R.string.search_games),
        Modifier.fillMaxWidth().padding(bottom = Space.sm).focusRequester(search),
    )
    FadingColumn {
        games.forEach { game ->
            PickRow(game.title, null, chosen = setup.game == game.id, onClick = { onPick(game.id) })
        }
    }
    LaunchedEffect(Unit) { search.requestFocus() }
}

@Composable
private fun PickerTitle(text: String) {
    Text(text, style = MuninnType.title, modifier = Modifier.padding(bottom = Space.sm))
}

/** A picker's title over its rows; the first row takes focus when the picker opens. */
@Composable
private fun PickList(
    title: String,
    key: Picker,
    rows: @Composable (first: FocusRequester) -> Unit,
) {
    val first = remember(key) { FocusRequester() }
    PickerTitle(title)
    FadingColumn { rows(first) }
    LaunchedEffect(key) { first.requestFocus() }
}

@Composable
private fun PickRow(
    title: String,
    detail: String?,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    SplitRowFrame(onClick, modifier.fillMaxWidth().heightIn(min = Size.compactRow), vertical = Space.xs) { focused ->
        Text(
            title,
            style = MuninnType.body,
            fontWeight = if (chosen) androidx.compose.ui.text.font.FontWeight.Bold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        detail?.let {
            Text(
                it,
                style = MuninnType.caption,
                color = if (focused) colors.textOnFocus else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Space.md),
            )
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
