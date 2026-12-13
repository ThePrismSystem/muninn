package io.github.theprismsystem.muninn.app

import java.time.ZoneId

/** The rail's own screens, which sit on top of whatever results screen was open. */
private fun Screen.isRailScreen() = this == Screen.Data || this == Screen.Debug || this == Screen.Record

private fun AppState.railResults(zone: ZoneId): AppState {
    val under = stack.dropLastWhile { it.isRailScreen() }
    return if (under.isEmpty() || under.size == stack.size) this else copy(stack = under).focused(zone)
}

private fun AppState.railRecord(): AppState {
    val under = stack.dropLastWhile { it.isRailScreen() }
    return if (top == Screen.Record) this else copy(stack = under + Screen.Record, picking = null)
}

/** Debug info sits on the Data screen, so Data goes back to it. */
private fun AppState.railData(): AppState =
    when (top) {
        Screen.Data -> this
        Screen.Debug -> copy(stack = stack.dropLast(1))
        else -> copy(stack = stack + Screen.Data, picking = null)
    }

/** The rail's items, and the Record screen a launch reopens for a session in progress. */
internal fun AppState.rail(
    action: Action,
    zone: ZoneId,
): AppState =
    when (action) {
        Action.RailResults -> railResults(zone)
        Action.RailData -> railData()
        Action.RailRecord -> railRecord()
        Action.ResumeSession -> copy(stack = CONSOLES + Screen.Record, picking = null)
        else -> this
    }
