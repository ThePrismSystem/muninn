package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup
import java.time.ZoneId

private val CONSOLES = listOf(Screen.Consoles(null))

/** Where the app opens: the group saved, else the one detected, else Adreno 740; and the last player viewed. */
internal fun initialState(
    settings: Settings,
    detected: GpuGroup?,
    hasSample: Boolean,
): AppState =
    AppState(
        data = DataState.Loading,
        group = settings.group ?: detected ?: GpuGroup.ADRENO_740,
        stack = settings.lastViewed?.let { (console, player) -> playerStack(console, player) } ?: CONSOLES,
        focusedDriver = null,
        picking = null,
        bottomScreen = false,
        useSample = hasSample && settings.useSample != false,
        canUseSample = hasSample,
    )

private fun playerStack(
    console: String,
    player: String,
) = listOf(Screen.Consoles(console), Screen.Player(console, player))

/** Shows new data, keeping the screens when every one still has its result, else going back to the consoles. */
internal fun AppState.showing(
    ready: DataState.Ready,
    zone: ZoneId,
): AppState {
    val next = copy(data = ready)
    val resolves =
        stack.all { screen ->
            screen.playerKey?.let { (c, p) -> ready.data.result(group, c, p) != null }
                ?: true
        }
    return when {
        // The data or device screen on top stays where it is.
        !resolves -> {
            val settings = listOfNotNull(top.takeIf { it == Screen.Data || it == Screen.Device })
            next.copy(stack = CONSOLES + settings, picking = null, focusedDriver = null)
        }
        focusedDriver == null -> next.focused(zone)
        else -> next
    }
}

private fun AppState.back(zone: ZoneId): AppState =
    when {
        picking != null -> copy(picking = null)
        stack.size > 1 -> copy(stack = stack.dropLast(1)).focused(zone)
        else -> this
    }

private fun AppState.selectConsole(console: String): AppState =
    if (top is Screen.Consoles) copy(stack = stack.dropLast(1) + Screen.Consoles(console)) else this

private fun AppState.railResults(zone: ZoneId): AppState {
    val under = stack.dropLastWhile { it is Screen.Data }
    return if (under.isEmpty() || under.size == stack.size) this else copy(stack = under).focused(zone)
}

private fun AppState.railData(): AppState =
    if (top is Screen.Data) this else copy(stack = stack + Screen.Data, picking = null)

private fun AppState.toConsoles(): AppState {
    val consoles = top.playerKey?.let { (console, _) -> listOf(Screen.Consoles(console)) }
    return if (consoles == null) this else copy(stack = consoles, picking = null, focusedDriver = null)
}

/** The same player in another group when it has a result there, else that group's consoles. */
private fun AppState.chooseGroup(
    chosen: GpuGroup,
    zone: ZoneId,
): AppState {
    val counterpart =
        stack
            .lastOrNull { it.playerKey != null }
            ?.playerKey
            ?.takeIf { (console, player) -> results?.result(chosen, console, player) != null }
    val screens = counterpart?.let { (console, player) -> playerStack(console, player) } ?: CONSOLES
    return copy(group = chosen, stack = screens, picking = null).focused(zone)
}

/** The state after a navigation action. Data actions change nothing here; the view model runs them. */
internal fun AppState.after(
    action: Action,
    zone: ZoneId,
): AppState =
    when (action) {
        is Action.Step -> step(action, zone)
        is Action.Open -> open(action.screen, zone)
        Action.Back -> back(zone)
        is Action.SelectConsole -> selectConsole(action.console)
        Action.RailResults -> railResults(zone)
        Action.RailData -> railData()
        Action.ResumeSession -> copy(stack = CONSOLES + Screen.Record, picking = null)
        Action.ToConsoles -> toConsoles()
        is Action.FocusDriver -> copy(focusedDriver = action.driver, driverFocused = true)
        Action.LeaveDrivers -> copy(driverFocused = false)
        is Action.ChooseGroup -> chooseGroup(action.group, zone)
        is Action.BottomScreen -> copy(bottomScreen = action.attached, picking = picking.takeIf { action.attached })
        Action.Refresh, is Action.UseSample -> this
    }
