package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.runtime.saveable.Saver
import io.github.theprismsystem.muninn.app.DriverGroup
import io.github.theprismsystem.muninn.session.RequestedApp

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

internal val OpenPicker = Saver<Picker?, String>(save = { it?.token() }, restore = ::pickerOf)

internal val Opener = Saver<Picker, String>(save = { it.token() }, restore = { pickerOf(it) ?: Picker.Player })
