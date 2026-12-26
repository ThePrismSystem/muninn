package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.ConsoleEntry
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal val VITA_NEXT =
    RequestedApp("org.example.vita.next", "Vita Next", listOf("libhook_impl.so", "libmain_hook.so"))

class OtherAppTest {
    private val catalog = sampleCatalog()

    @Test
    fun offersOnlyAppsTheCatalogLacks() {
        val known = RequestedApp(catalog.player("eden-duo").packages.first(), "Eden Duo", VITA_NEXT.libraries)
        assertEquals(listOf(VITA_NEXT), otherApps(listOf(known, VITA_NEXT), catalog))
        assertEquals(listOf(VITA_NEXT), otherApps(listOf(known, VITA_NEXT), catalog.withApp(VITA_NEXT)))
    }

    @Test
    fun asksOnlyForConsolesWithGames() {
        val empty = catalog.copy(consoles = catalog.consoles + ConsoleEntry("pc", "PC"))
        assertEquals(catalog.consoles, playableConsoles(empty))
    }

    @Test
    fun addsTheAppAsAPlayerOfEveryConsole() {
        val player = catalog.withApp(VITA_NEXT).player(OTHER_PLAYER)
        assertEquals("Vita Next", player.name)
        assertEquals(listOf("org.example.vita.next"), player.packages)
        assertEquals(catalog.consoles.map { it.id }, player.consoles)
        assertNull(player.kind)
        assertSame(catalog, catalog.withApp(null))
    }

    @Test
    fun neverListsTheAppAmongTheCatalogsPlayers() {
        assertEquals(playerChoices(catalog), playerChoices(catalog.withApp(VITA_NEXT)))
    }

    @Test
    fun keepsTheGameOnlyOnTheSameConsole() {
        val setup = Setup(console = "switch", player = "eden-duo", game = "tears-of-the-kingdom")
        val same = setup.withApp(VITA_NEXT, "switch")
        assertEquals(setup.copy(player = OTHER_PLAYER, app = VITA_NEXT), same)
        val other = setup.withApp(VITA_NEXT, "wii-u")
        assertEquals("wii-u" to null, other.console to other.game)
    }

    @Test
    fun forgetsTheAppForACatalogPlayer() {
        val choice = playerChoices(catalog).first()
        val setup = Setup().withApp(VITA_NEXT, choice.console.id).withPlayer(choice)
        assertNull(setup.app)
        assertEquals(choice.player.id, setup.player)
    }

    @Test
    fun startsWithTheAppLikeAnyPlayer() {
        val setup =
            Setup(
                drivers = listOf(StockPick, CustomDriver("k11mch1", "v26.1.0")),
                game = "tears-of-the-kingdom",
                console = "switch",
                targetFps = 30.0,
                performanceMode = PERFORMANCE_MODES.last(),
                fanSetting = FAN_SETTINGS.first(),
            ).withApp(VITA_NEXT, "switch")
        val model = catalog.thorModels.first()
        val withApp = catalog.withApp(VITA_NEXT)
        assertTrue(setupIssues(setup, withApp, model, "0.9.2").isEmpty())
        assertEquals(listOf(SetupIssue.NotInstalled("Vita Next")), setupIssues(setup, withApp, model, null))
        val info = sessionInfo(checkNotNull(setup.ready()), DeviceSettings(), model, "AYN", "0.9.2")
        assertEquals(OTHER_PLAYER to VITA_NEXT, info.player to info.app)
    }
}
