package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.ResultsData
import java.time.Instant

sealed interface DataState {
    data object Loading : DataState

    data class Ready(
        val data: ResultsData,
        /** The site's sample, shown tagged "Sample data". */
        val sample: Boolean,
        /** When a refresh last reached the server; null for the sample. */
        val lastChecked: Instant?,
        /** Why the last refresh failed, while older results stay on screen. */
        val failure: Failure?,
    ) : DataState

    /** No results to show: nothing cached and the refresh failed. */
    data class Failed(
        val failure: Failure,
    ) : DataState
}

data class AppState(
    val data: DataState,
    val group: GpuGroup,
    /** Never empty; the last screen is on top. */
    val stack: List<Screen>,
    /** The driver the top screen has focused, which the bottom screen shows. */
    val focusedDriver: String?,
    /** The game the bottom screen's picker has selected, while it is picking. */
    val picking: Int?,
    val bottomScreen: Boolean,
    val useSample: Boolean,
    /** Whether this build carries the sample, which only debug builds do. */
    val canUseSample: Boolean,
    /** Whether a driver row, or a player row in a comparison, holds focus now, rather than a tab, link or the rail. */
    val driverFocused: Boolean = false,
)

sealed interface Action {
    data class Open(
        val screen: Screen,
    ) : Action

    data object Back : Action

    data class SelectConsole(
        val console: String,
    ) : Action

    data object RailResults : Action

    data object RailData : Action

    data object RailRecord : Action

    /** Back on the Record screen at launch, because a session was in progress. */
    data object ResumeSession : Action

    data object ToConsoles : Action

    data class FocusDriver(
        val driver: String,
    ) : Action

    /** Focus left the driver rows for a tab, a link or the rail. */
    data object LeaveDrivers : Action

    data class ChooseGroup(
        val group: GpuGroup,
    ) : Action

    data object Refresh : Action

    data class UseSample(
        val on: Boolean,
    ) : Action

    data class BottomScreen(
        val attached: Boolean,
    ) : Action

    /** Comparing one game's players. */
    sealed interface Compare : Action

    /** A game picked in a console's list. */
    data class CompareGame(
        val game: String,
    ) : Compare

    /** From a player's game to every player that has it. */
    data object ComparePlayers : Compare

    /** Shows this player's fastest run beside the list. */
    data class SelectPlayer(
        val player: String,
    ) : Compare

    /** Opens this player's own screen for the game. */
    data class OpenCompared(
        val player: String,
    ) : Compare

    /** Moves within the player on screen: its tabs, its numbered games and the game picker. */
    sealed interface Step : Action

    data object PreviousPlayer : Step

    data object NextPlayer : Step

    /** A tab tapped or pressed: the console's player with this id. */
    data class SwitchPlayer(
        val player: String,
    ) : Step

    /** A game touched on the bottom screen or chosen in the game list: opens it, or takes the game screen's place. */
    data class PickGame(
        val game: String,
    ) : Step

    data object PreviousGame : Step

    data object NextGame : Step

    data object StartPicking : Step

    data class MovePick(
        val by: Int,
    ) : Step

    data object ChoosePick : Step
}

internal val AppState.top: Screen
    get() = stack.last()

internal val AppState.results: ResultsData?
    get() = (data as? DataState.Ready)?.data

/** The result for the top screen's player in the current group. */
internal val AppState.topResult
    get() = top.playerKey?.let { (console, player) -> results?.result(group, console, player) }
