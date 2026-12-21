package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.ConsoleEntry
import io.github.theprismsystem.muninn.data.CustomDrivers
import io.github.theprismsystem.muninn.data.PlayerEntry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The player id of a session whose app the catalog lacks. The catalog gives it to no player. */
const val OTHER_PLAYER = "other"

/** An installed app that can load a custom driver, as a session sends it when the catalog lacks it. */
@Serializable
data class RequestedApp(
    @SerialName("package") val packageName: String,
    val name: String,
    /** The driver libraries found in its APKs. */
    val libraries: List<String>,
)

private val GENERAL_STEPS =
    listOf(
        "Open the app's settings and find its GPU driver setting.",
        "Pick the driver there. Add its zip first if it isn't listed.",
        "Relaunch the game.",
    )

/** Whether one of the catalog's own players has [app]'s package. */
fun Catalog.lists(app: RequestedApp): Boolean = players.any { it.id != OTHER_PLAYER && app.packageName in it.packages }

/** The consoles with games to pick from, in catalog order. */
fun playableConsoles(catalog: Catalog): List<ConsoleEntry> {
    val withGames = catalog.games.mapTo(mutableSetOf()) { it.console }
    return catalog.consoles.filter { it.id in withGames }
}

/** The [apps] no catalog player covers. */
fun otherApps(
    apps: List<RequestedApp>,
    catalog: Catalog,
): List<RequestedApp> = apps.filterNot(catalog::lists)

/** The catalog with [app] as the player "other" on every console, or as it is without one. */
fun Catalog.withApp(app: RequestedApp?): Catalog =
    if (app == null) {
        this
    } else {
        val player =
            PlayerEntry(
                id = OTHER_PLAYER,
                name = app.name,
                consoles = consoles.map { it.id },
                packages = listOf(app.packageName),
                renderers = listOf("vulkan"),
                customDrivers = CustomDrivers(GENERAL_STEPS, writtenFor = ""),
            )
        copy(players = players + player)
    }

/** The setup for [app] on [console], keeping the game picked so far only on the same console. */
fun Setup.withApp(
    app: RequestedApp,
    console: String,
): Setup =
    copy(
        console = console,
        player = OTHER_PLAYER,
        app = app,
        game = game.takeIf { this.console == console },
    )
