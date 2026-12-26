package io.github.theprismsystem.muninn.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.Action
import io.github.theprismsystem.muninn.app.AppState
import io.github.theprismsystem.muninn.app.DataState
import io.github.theprismsystem.muninn.app.RELEASES_URL
import io.github.theprismsystem.muninn.app.Screen
import io.github.theprismsystem.muninn.app.SessionAction
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.StatusAction
import io.github.theprismsystem.muninn.app.canCompare
import io.github.theprismsystem.muninn.app.dataView
import io.github.theprismsystem.muninn.app.deviceChoices
import io.github.theprismsystem.muninn.app.focusedPanel
import io.github.theprismsystem.muninn.app.hints
import io.github.theprismsystem.muninn.app.needsUpdate
import io.github.theprismsystem.muninn.app.sessionBack
import io.github.theprismsystem.muninn.app.sessionHints
import io.github.theprismsystem.muninn.app.statusMessage
import io.github.theprismsystem.muninn.app.top
import io.github.theprismsystem.muninn.app.topResult
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.results.compareMeta
import io.github.theprismsystem.muninn.results.compareView
import io.github.theprismsystem.muninn.results.consoleName
import io.github.theprismsystem.muninn.results.driverName
import io.github.theprismsystem.muninn.results.gameChoices
import io.github.theprismsystem.muninn.results.gameView
import io.github.theprismsystem.muninn.results.gpuName
import io.github.theprismsystem.muninn.results.groupLine
import io.github.theprismsystem.muninn.results.homeView
import io.github.theprismsystem.muninn.results.playerView
import io.github.theprismsystem.muninn.ui.components.Legend
import io.github.theprismsystem.muninn.ui.components.LocalQuietFocus
import io.github.theprismsystem.muninn.ui.components.Rail
import io.github.theprismsystem.muninn.ui.components.RailItem
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.components.rememberOpenLink
import io.github.theprismsystem.muninn.ui.theme.Size
import java.time.ZoneId

/** The top screen: rail, the screen on top of the stack, and the face-button legend. */
@Composable
fun MuninnApp(
    state: AppState,
    act: (Action) -> Unit,
    zone: ZoneId,
    sessions: SessionState,
    sessionAct: (SessionAction) -> Unit,
    tools: CaptureTools,
    modifier: Modifier = Modifier,
    /** Debug info's needs; null in release builds. */
    debug: DebugTools? = null,
) {
    val onRecord = state.top == Screen.Record
    val openLink = rememberOpenLink()
    val inSession = if (onRecord) sessionBack(sessions) else null
    BackHandler(enabled = state.stack.size > 1 || state.picking != null || inSession != null) {
        inSession?.let(sessionAct) ?: act(Action.Back)
    }
    Row(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Rail(
            current = railItem(state.top),
            onSelect = {
                act(
                    when (it) {
                        RailItem.RESULTS -> Action.RailResults
                        RailItem.RECORD -> Action.RailRecord
                        RailItem.DATA -> Action.RailData
                    },
                )
            },
            onKoFi = { openLink(KO_FI_URL) },
        )
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = Size.mainSide, end = Size.mainSide, top = Size.mainTop),
        ) {
            Box(Modifier.weight(1f)) {
                CompositionLocalProvider(
                    LocalQuietFocus provides (state.picking != null),
                ) {
                    when {
                        onRecord -> RecordScreen(sessions, sessionAct, zone, tools)
                        state.top in SETTINGS -> SettingsScreen(state, act, zone, sessions, debug)
                        state.top is Screen.ConsoleGames || state.top is Screen.Compare ->
                            ComparisonScreens(state, act, zone)
                        else -> TopScreen(state, act, zone)
                    }
                }
            }
            Legend(if (onRecord) sessionHints(sessions) else hints(state))
        }
    }
}

private fun railItem(top: Screen): RailItem =
    when (top) {
        Screen.Data, Screen.Debug -> RailItem.DATA
        Screen.Record -> RailItem.RECORD
        else -> RailItem.RESULTS
    }

private val SETTINGS = setOf(Screen.Device, Screen.Data, Screen.Debug)

private const val KO_FI_URL = "https://ko-fi.com/theprismsystem"

/** Device, Data and Debug info: the screens that work whether or not results have loaded. */
@Composable
private fun SettingsScreen(
    state: AppState,
    act: (Action) -> Unit,
    zone: ZoneId,
    sessions: SessionState,
    debug: DebugTools?,
) {
    when (state.top) {
        Screen.Device ->
            DeviceScreen(deviceChoices((state.data as? DataState.Ready)?.data?.catalog, state.group), act)
        Screen.Data ->
            DataScreen(
                dataView(state, zone),
                state.useSample,
                act,
                rememberOpenLink(),
                onDebug = debug?.let { { act(Action.Open(Screen.Debug)) } },
            )
        else -> debug?.let { DebugScreen(it, state, sessions) }
    }
}

@Composable
private fun TopScreen(
    state: AppState,
    act: (Action) -> Unit,
    zone: ZoneId,
) {
    val openLink = rememberOpenLink()
    val ready = state.data as? DataState.Ready
    val top = state.top
    val result = state.topResult
    when {
        ready == null || result == null || statusMessage(state.data, state.group) != null -> ResultsScreen(state, act)
        top is Screen.Player -> {
            val view = remember(ready.data, result, zone) { playerView(ready.data, result, zone) }
            PlayerScreen(
                view,
                groupLine(ready.data.catalog, state.group),
                ready.sample,
                state.focusedDriver,
                act,
                releaseUrl = {
                    ready.data.catalog
                        .driverName(it)
                        .releaseUrl
                },
                openLink = openLink,
                onUpdate = if (needsUpdate(state.data)) ({ openLink(RELEASES_URL) }) else null,
            )
        }
        top is Screen.Game -> {
            val view = remember(ready.data, result, top.game, zone) { gameView(ready.data, result, top.game, zone) }
            GameScreen(
                view,
                ready.sample,
                state.focusedDriver,
                act,
                {
                    ready.data.catalog
                        .driverName(it)
                        .releaseUrl
                },
                openLink,
                onCompare = if (canCompare(state)) ({ act(Action.ComparePlayers) }) else null,
            )
        }
        top is Screen.Games -> {
            val panel = remember(ready.data, result, top.driver, zone) { focusedPanel(state, zone) }
            panel?.let {
                DriverPanelScreen(it, onGame = { game ->
                    act(Action.PickGame(game))
                }, openLink, sample = ready.sample)
            }
        }
        else -> ResultsScreen(state, act)
    }
}

/** A console's games and one game's players, or the status in their place. */
@Composable
private fun ComparisonScreens(
    state: AppState,
    act: (Action) -> Unit,
    zone: ZoneId,
) {
    val ready = state.data as? DataState.Ready
    val top = state.top
    when {
        ready == null || statusMessage(state.data, state.group) != null -> ResultsScreen(state, act)
        top is Screen.ConsoleGames -> ConsoleGames(ready, state.group, top, act, zone)
        top is Screen.Compare -> Comparison(ready, state.group, top, act, zone)
    }
}

@Composable
private fun ConsoleGames(
    ready: DataState.Ready,
    group: GpuGroup,
    screen: Screen.ConsoleGames,
    act: (Action) -> Unit,
    zone: ZoneId,
) {
    val choices =
        remember(ready.data, group, screen.console) { gameChoices(ready.data, group, screen.console) }
    val catalog = ready.data.catalog
    ConsoleGamesScreen(
        "${catalog.consoleName(screen.console)} · ${catalog.gpuName(group)}",
        remember(ready.data, zone) { compareMeta(ready.data, zone) },
        choices,
        screen.game,
        ready.sample,
        onGame = { act(Action.CompareGame(it)) },
    )
}

@Composable
private fun Comparison(
    ready: DataState.Ready,
    group: GpuGroup,
    screen: Screen.Compare,
    act: (Action) -> Unit,
    zone: ZoneId,
) {
    val view =
        remember(ready.data, group, screen.console, screen.game, zone) {
            compareView(ready.data, group, screen.console, screen.game, zone)
        }
    view?.let { CompareScreen(it, screen.player, ready.sample, act, rememberOpenLink()) }
}

/** The consoles, player, game and game-list screens, or the status in their place. */
@Composable
private fun ResultsScreen(
    state: AppState,
    act: (Action) -> Unit,
) {
    val ready = state.data as? DataState.Ready
    val openLink = rememberOpenLink()
    val changeDevice: @Composable () -> Unit = {
        TonalButton(stringResource(R.string.change_device), onClick = { act(Action.Open(Screen.Device)) })
    }
    Column {
        TitleRow(
            stringResource(R.string.results_title),
            context = ready?.let { groupLine(it.data.catalog, state.group) },
            sample = ready?.sample == true,
        ) {
            if (needsUpdate(
                    state.data,
                )
            ) {
                TonalButton(stringResource(R.string.get_update), onClick = { openLink(RELEASES_URL) })
            }
            if (ready != null) changeDevice()
        }
        val message = statusMessage(state.data, state.group)
        val top = state.stack.last()
        when {
            message != null ->
                StatusScreen(message, onAction = { action ->
                    if (action == StatusAction.RETRY) act(Action.Refresh) else openLink(RELEASES_URL)
                })
            ready != null && top is Screen.Consoles -> {
                val sections = remember(ready.data, state.group) { homeView(ready.data, state.group) }
                ConsolesScreen(sections, sections.find { it.console == top.console } ?: sections.first(), act)
            }
        }
    }
}
