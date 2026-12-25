package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.CapsCopy
import io.github.theprismsystem.muninn.app.DriverGroup
import io.github.theprismsystem.muninn.app.READ_NOTE
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.capsCopy
import io.github.theprismsystem.muninn.app.fanText
import io.github.theprismsystem.muninn.app.plainNumber
import io.github.theprismsystem.muninn.app.setupIssueText
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.results.driverName
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.FAN_SETTINGS
import io.github.theprismsystem.muninn.session.PERFORMANCE_MODES
import io.github.theprismsystem.muninn.session.Renderer
import io.github.theprismsystem.muninn.session.RequestedApp
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.UNREAD_STOCK
import io.github.theprismsystem.muninn.session.driverId
import io.github.theprismsystem.muninn.session.estimateMinutes
import io.github.theprismsystem.muninn.session.parseFps
import io.github.theprismsystem.muninn.session.toggle
import io.github.theprismsystem.muninn.ui.components.AddChip
import io.github.theprismsystem.muninn.ui.components.DriverChip
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.NumberField
import io.github.theprismsystem.muninn.ui.components.PrimaryButton
import io.github.theprismsystem.muninn.ui.components.Segmented
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.components.seamBelow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import kotlinx.coroutines.flow.drop

private val RENDERERS = listOf("Vulkan", "OpenGL")
private val PRESET_TARGETS = listOf(30.0, 60.0)

/** What the setup's left column shows in place of the form. Back steps out of each one. */
internal sealed interface Picker {
    /** Where Back goes: the picker that opened this one, or null for the form. */
    fun back(): Picker? =
        when (this) {
            is Releases -> Sources
            is AppConsole -> Apps
            Apps -> Player
            Player, Game, Sources -> null
        }

    data object Player : Picker

    /** The installed apps the catalog lacks. */
    data object Apps : Picker

    data class AppConsole(
        val app: RequestedApp,
    ) : Picker

    data object Game : Picker

    data object Sources : Picker

    data class Releases(
        val group: DriverGroup,
    ) : Picker
}

/**
 * What survives of the open picker when Android ends the process. A picker built from live
 * data, an app's consoles or a source's releases, comes back as the list it was picked from.
 */
internal fun Picker.token(): String =
    when (this) {
        Picker.Player -> "player"
        Picker.Apps, is Picker.AppConsole -> "apps"
        Picker.Game -> "game"
        Picker.Sources, is Picker.Releases -> "sources"
    }

internal fun pickerOf(token: String?): Picker? =
    when (token) {
        "player" -> Picker.Player
        "apps" -> Picker.Apps
        "game" -> Picker.Game
        "sources" -> Picker.Sources
        else -> null
    }

private val OpenPicker = Saver<Picker?, String>(save = { it?.token() }, restore = ::pickerOf)

private val Opener = Saver<Picker, String>(save = { it.token() }, restore = { pickerOf(it) ?: Picker.Player })

/** The rows that open a picker, so focus goes back to the one that opened it. */
internal class SetupFocus {
    val player = FocusRequester()
    val game = FocusRequester()
    val drivers = FocusRequester()

    fun opener(picker: Picker): FocusRequester =
        when (picker) {
            Picker.Player, Picker.Apps, is Picker.AppConsole -> player
            Picker.Game -> game
            Picker.Sources, is Picker.Releases -> drivers
        }
}

/** A new session: the player, game, renderer, drivers, target and Thor settings, then Start. */
@Composable
fun SetupScreen(
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    var picker by rememberSaveable(stateSaver = OpenPicker) { mutableStateOf(null) }
    var opener by rememberSaveable(stateSaver = Opener) { mutableStateOf(Picker.Player) }
    val focus = remember { SetupFocus() }
    val edit: EditSetup = { change -> act(SessionAction.Edit(change)) }
    Column {
        TitleRow(
            stringResource(
                if (state.setupEntry ==
                    Entry.TYPED
                ) {
                    R.string.new_typed_session
                } else {
                    R.string.new_session
                },
            ),
        )
        RecordColumns(
            left = {
                val open = picker
                if (open == null) {
                    SetupForm(state.setup, state.thor, catalog, focus, onPick = {
                        opener = it
                        picker = it
                    }, edit, { act(SessionAction.AskClusterTune) }, Modifier.weight(1f))
                } else {
                    SetupPicker(
                        open,
                        state,
                        catalog,
                        onPicker = { picker = it },
                        edit,
                        onFindApps = { act(SessionAction.FindApps) },
                        Modifier.weight(1f),
                    )
                }
            },
            right = { RunOrder(state, catalog, act) },
        )
    }
    LaunchedEffect(picker) { if (picker == null) focus.opener(opener).requestFocus() }
}

@Composable
private fun SetupForm(
    setup: Setup,
    thor: Reading?,
    catalog: Catalog,
    focus: SetupFocus,
    onPick: (Picker) -> Unit,
    edit: EditSetup,
    onAskClusterTune: () -> Unit,
    modifier: Modifier,
) {
    val console = catalog.consoles.find { it.id == setup.console }?.name
    val player = setup.player?.let { "$console · ${catalog.playerOf(it).name}" }
    FadingColumn(modifier.fillMaxWidth()) {
        FormRow(
            stringResource(R.string.player),
            player,
            { onPick(Picker.Player) },
            Modifier.focusRequester(focus.player),
        )
        FormRow(
            stringResource(R.string.game),
            catalog.games.find { it.id == setup.game }?.title,
            { onPick(if (setup.player == null) Picker.Player else Picker.Game) },
            Modifier.focusRequester(focus.game),
        )
        FormLine(stringResource(R.string.renderer)) {
            Segmented(RENDERERS, setup.renderer.ordinal, { index ->
                edit { it.copy(renderer = Renderer.entries[index]) }
            })
        }
        DriversLine(setup, catalog, focus.drivers, onAdd = { onPick(Picker.Sources) }, edit)
        TargetLine(setup, edit)
        ThorLines(setup, thor, edit, onAskClusterTune)
    }
}

/**
 * The Thor's own settings. What Muninn read shows as a fact, since the session keeps it; a
 * picker stands in only where Muninn couldn't read it. The clock caps come last.
 */
@Composable
private fun ThorLines(
    setup: Setup,
    thor: Reading?,
    edit: EditSetup,
    onAskClusterTune: () -> Unit,
) {
    val read = thor?.settings
    val performance = read?.performanceMode
    val fan = read?.let(::fanText)
    FormLine(stringResource(R.string.performance_mode)) {
        if (performance != null) {
            ReadValue(performance)
        } else {
            Segmented(PERFORMANCE_MODES, PERFORMANCE_MODES.indexOf(setup.performanceMode), { index ->
                edit { it.copy(performanceMode = PERFORMANCE_MODES[index]) }
            })
        }
    }
    FormLine(stringResource(R.string.fan)) {
        if (fan != null) {
            ReadValue(fan)
        } else {
            Segmented(
                FAN_SETTINGS,
                FAN_SETTINGS.indexOf(setup.fanSetting),
                { index -> edit { it.copy(fanSetting = FAN_SETTINGS[index]) } },
            )
        }
    }
    CapsLine(capsCopy(thor), onAskClusterTune)
}

/** A setting Muninn read, set like a chosen value in a setup row; muted when it couldn't be read. */
@Composable
private fun ReadValue(
    text: String,
    unread: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text,
        style = MuninnType.splitName,
        color = if (unread) scheme.onSurfaceVariant else scheme.onSurface,
        textAlign = TextAlign.End,
    )
}

/** The clock caps: the tuning profile or the caps themselves, what they mean, and Use ClusterTune. */
@Composable
private fun CapsLine(
    copy: CapsCopy,
    onAskClusterTune: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.formRow)
            .seamBelow(MaterialTheme.colorScheme.outlineVariant)
            .padding(horizontal = Size.rowPadding, vertical = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(Space.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.clock_caps), style = MuninnType.body, color = muted)
            ReadValue(copy.value, copy.unread)
        }
        copy.notes.forEach { Text(it, style = MuninnType.caption, color = muted) }
        if (copy.askClusterTune) {
            TonalButton(
                stringResource(R.string.use_clustertune),
                onClick = onAskClusterTune,
                modifier = Modifier.padding(top = Space.xs),
            )
        }
    }
}

/** A setup row that opens a picker: the label, and the choice or "Choose" at the right. */
@Composable
private fun FormRow(
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = LocalSplitsColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SplitRowFrame(onClick, modifier.fillMaxWidth().heightIn(min = Size.formRow), vertical = Space.sm) { focused ->
        Text(
            label,
            style = MuninnType.body,
            color = if (focused) colors.textOnFocus else muted,
            modifier = Modifier.padding(end = Space.md),
        )
        Text(
            value ?: stringResource(R.string.choose),
            style = MuninnType.splitName,
            color = if (value == null) muted else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
    }
}

/** How the setup screens change the setup: a change applied to the setup as it stands then. */
internal typealias EditSetup = ((Setup) -> Setup) -> Unit

/** A setup row with its own control; the control moves under the label when they don't fit side by side. */
@Composable
private fun FormLine(
    label: String,
    control: @Composable () -> Unit,
) {
    FlowRow(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.formRow)
            .seamBelow(MaterialTheme.colorScheme.outlineVariant)
            .padding(horizontal = Size.rowPadding, vertical = Space.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Space.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MuninnType.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        control()
    }
}

@Composable
private fun DriversLine(
    setup: Setup,
    catalog: Catalog,
    addFocus: FocusRequester,
    onAdd: () -> Unit,
    edit: EditSetup,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .seamBelow(MaterialTheme.colorScheme.outlineVariant)
            .padding(horizontal = Size.rowPadding, vertical = Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Text(
            stringResource(R.string.drivers_to_compare),
            style = MuninnType.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            DriverChip(
                catalog.driverName(driverId(UNREAD_STOCK)).label,
                chosen = setup.drivers.any { it is StockDriver },
                onClick = { edit { it.toggle(UNREAD_STOCK) } },
            )
            setup.drivers.filterIsInstance<CustomDriver>().forEach { ref ->
                DriverChip(catalog.driverName(driverId(ref)).label, chosen = true, onClick = {
                    // The chip leaves with the driver, so focus moves on to Add driver.
                    addFocus.requestFocus()
                    edit { it.toggle(ref) }
                })
            }
            AddChip(stringResource(R.string.add_driver), onAdd, Modifier.focusRequester(addFocus))
        }
    }
}

/** 30, 60 or Other, with a field for the other target. */
@Composable
private fun TargetLine(
    setup: Setup,
    edit: EditSetup,
) {
    val target = setup.targetFps
    var other by remember { mutableStateOf(target != null && target !in PRESET_TARGETS) }
    val typed = rememberTextFieldState(target?.takeIf { it !in PRESET_TARGETS }?.let(::plainNumber).orEmpty())
    val field = remember { FocusRequester() }
    // Typing the other target edits the setup as the owner types.
    LaunchedEffect(typed) {
        snapshotFlow { typed.text.toString() }.drop(1).collect { text -> edit { it.copy(targetFps = parseFps(text)) } }
    }
    val selected = if (other) PRESET_TARGETS.size else PRESET_TARGETS.indexOf(target)
    val label = stringResource(R.string.target_frame_rate)
    val options = PRESET_TARGETS.map(::plainNumber) + stringResource(R.string.other)
    FormLine(label) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalAlignment = Alignment.CenterVertically) {
            if (other) {
                NumberField(label, typed, Modifier.width(Size.shortField).focusRequester(field), showLabel = false)
            }
            Segmented(options, selected, { index ->
                other = index == PRESET_TARGETS.size
                edit { it.copy(targetFps = PRESET_TARGETS.getOrNull(index) ?: parseFps(typed.text.toString())) }
            })
        }
    }
    LaunchedEffect(other) { if (other && typed.text.isEmpty()) field.requestFocus() }
}

/** The right column: the drivers to run, how long it takes, and Start with what it still needs. */
@Composable
private fun RunOrder(
    state: SessionState,
    catalog: Catalog,
    act: (SessionAction) -> Unit,
) {
    val drivers = state.setup.drivers
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val soft = LocalSplitsColors.current.textSoft
    Column(Modifier.fillMaxHeight()) {
        FadingColumn(Modifier.weight(1f)) {
            Text(stringResource(R.string.run_order), style = MuninnType.title)
            Text(
                stringResource(R.string.run_order_body),
                style = MuninnType.label,
                color = muted,
                modifier = Modifier.padding(top = Space.xs),
            )
            Column(Modifier.padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                drivers.forEach { Text(catalog.driverName(driverId(it)).label, style = MuninnType.body) }
            }
            if (drivers.isNotEmpty()) {
                Text(
                    estimateMinutes(drivers.size).let { pluralStringResource(R.plurals.minutes, it, it) },
                    style = MuninnType.label,
                    color = soft,
                    modifier = Modifier.padding(top = Space.md),
                )
            }
            val read = state.thor?.settings
            if (read?.performanceMode != null || read?.fanSetting != null || read?.clocks != null) {
                Text(READ_NOTE, style = MuninnType.label, color = soft, modifier = Modifier.padding(top = Space.md))
            }
        }
        state.issues.firstOrNull()?.let {
            Text(
                setupIssueText(it),
                style = MuninnType.label,
                color = soft,
                modifier = Modifier.padding(top = Space.md),
            )
        }
        PrimaryButton(
            stringResource(R.string.start_session),
            onClick = { act(SessionAction.Start) },
            enabled = state.issues.isEmpty(),
            modifier = Modifier.padding(top = Space.sm),
            wide = true,
        )
    }
}
