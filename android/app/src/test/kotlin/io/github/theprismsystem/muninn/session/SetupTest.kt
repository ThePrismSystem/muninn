package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.app.SAVED_JSON
import io.github.theprismsystem.muninn.data.CustomDrivers
import io.github.theprismsystem.muninn.data.GpuGroup
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetupTest {
    @Test
    fun savesEveryField() {
        val setup =
            Setup(
                console = "switch",
                player = "other",
                app = VITA_NEXT,
                game = "witcher-3",
                renderer = Renderer.OPENGL,
                drivers = listOf(StockPick, CustomDriver("k11mch1", "v26.0.0_R8")),
                targetFps = 45.0,
                performanceMode = "Standard",
                fanSetting = "Quiet",
            )
        for (saved in listOf(setup, Setup())) {
            assertEquals(
                saved,
                SAVED_JSON.decodeFromString(Setup.serializer(), SAVED_JSON.encodeToString(Setup.serializer(), saved)),
            )
        }
    }

    private val catalog = sampleCatalog()
    private val model = catalog.thorModels.first { it.id == "thor-pro" }
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val purple = CustomDriver("purple-turnip", "T22")
    private val complete =
        Setup(
            console = "switch",
            player = "eden-duo",
            game = "tears-of-the-kingdom",
            drivers = listOf(StockPick, k11),
            targetFps = 30.0,
            performanceMode = PERFORMANCE_MODES.first(),
            fanSetting = FAN_SETTINGS.first(),
        )

    private fun issues(
        setup: Setup,
        installed: String? = "1.4.1",
    ) = setupIssues(setup, catalog, model, installed)

    @Test
    fun readValuesNeedNoPick() {
        val unpicked = complete.copy(performanceMode = null, fanSetting = null)
        val read = unpicked.withRead(DeviceSettings("Standard", "Custom", 55))
        assertEquals("Standard", read.performanceMode)
        assertEquals("Custom", read.fanSetting)
        assertTrue(setupIssues(read, catalog, model, "1.4.1").none { it is SetupIssue.PickPerformance })
        assertTrue(setupIssues(read, catalog, model, "1.4.1").none { it is SetupIssue.PickFan })
    }

    @Test
    fun startsNoSessionWithAChoiceMissing() {
        val missing =
            listOf(
                complete.copy(console = null),
                complete.copy(player = null),
                complete.copy(game = null),
                complete.copy(targetFps = null),
                complete.copy(performanceMode = null),
                complete.copy(fanSetting = null),
            )
        for (setup in missing) assertNull(setup.ready(), "$setup")
        val ready = assertNotNull(complete.ready())
        val info = sessionInfo(ready, DeviceSettings(), model, "build", "1.4.1")
        assertEquals(
            listOf(complete.console, complete.player, complete.game, complete.performanceMode, complete.fanSetting),
            listOf(info.console, info.player, info.game, info.performanceMode, info.fanSetting),
        )
        assertEquals(complete.targetFps, info.targetFps)
    }

    @Test
    fun unreadValuesStillNeedAPick() {
        val unpicked = complete.copy(performanceMode = null, fanSetting = null)
        assertEquals(unpicked, unpicked.withRead(DeviceSettings()))
        assertEquals(unpicked, unpicked.withRead(null))
        assertEquals("Sport", complete.copy(fanSetting = "Sport").withRead(DeviceSettings("Standard")).fanSetting)
    }

    @Test
    fun recordsOnlyPlayersThatRenderWithVulkanAndLoadCustomDrivers() {
        val eden = catalog.player("eden-duo")
        val glOnly = eden.copy(id = "gl-only", renderers = listOf("opengl"))
        val stockOnly = eden.copy(id = "stock-only", customDrivers = null)
        val both =
            eden.copy(
                id = "both",
                renderers = listOf("opengl", "vulkan"),
                customDrivers = CustomDrivers(listOf("x"), "1"),
            )
        val players = recordablePlayers(catalog.copy(players = listOf(eden, glOnly, stockOnly, both))).map { it.id }
        assertEquals(listOf("eden-duo", "both"), players)
    }

    @Test
    fun listsAPlayerOnceForEachConsoleItRuns() {
        val pairs = playerChoices(catalog).map { it.console.id to it.player.id }
        assertEquals(listOf("gamecube" to "dolphin", "wii" to "dolphin"), pairs.filter { it.second == "dolphin" })
        assertTrue("switch" to "eden-duo" in pairs)
        assertTrue(pairs.none { it.second == "peanuts-native" })
    }

    @Test
    fun offersStockThenEachSourceBuiltForTheGroupNewestFirst() {
        val choices = driverChoices(catalog, GpuGroup.ADRENO_740)
        assertEquals(StockPick, choices.first().ref)
        assertEquals("Stock", choices.first().label)
        assertTrue(choices.none { (it.ref as? CustomDriver)?.source == "whitebelyash-turnip-ci" })
        val purple =
            choices
                .mapNotNull { it.ref as? CustomDriver }
                .filter { it.source == "purple-turnip" }
                .map { it.release }
        assertEquals(listOf("T22", "T21"), purple)
        assertTrue(choices.any { it.label == "Mr. Purple Turnip T22" })
    }

    @Test
    fun aCompleteSetupHasNoIssues() {
        assertEquals(emptyList(), issues(complete))
    }

    @Test
    fun startsWithStockChosen() {
        assertEquals(listOf<PickedDriver>(StockPick), Setup().drivers)
    }

    @Test
    fun namesEachMissingChoice() {
        val missing =
            listOf(
                SetupIssue.PickPlayer,
                SetupIssue.TwoDrivers,
                SetupIssue.PickTarget,
                SetupIssue.PickPerformance,
                SetupIssue.PickFan,
            )
        assertEquals(missing, issues(Setup()))
        assertTrue(SetupIssue.PickGame in issues(complete.copy(game = null)))
        assertTrue(SetupIssue.PickPlayer in issues(complete.copy(console = "3ds")))
    }

    @Test
    fun stopsAtOpenGl() {
        assertTrue(SetupIssue.OpenGl in issues(complete.copy(renderer = Renderer.OPENGL)))
    }

    @Test
    fun needsTheCatalogAThorAndTheInstalledPlayer() {
        assertEquals(listOf(SetupIssue.NoCatalog), setupIssues(complete, null, model, "1.4.1"))
        assertTrue(SetupIssue.NotAThor in setupIssues(complete, catalog, null, "1.4.1"))
        assertTrue(SetupIssue.NotInstalled("Eden Duo") in issues(complete, installed = null))
    }

    @Test
    fun needsTwoDifferentDriversAndAtMostTwelve() {
        assertTrue(SetupIssue.TwoDrivers in issues(complete.copy(drivers = listOf(k11))))
        assertTrue(SetupIssue.TwoDrivers in issues(complete.copy(drivers = listOf(k11, k11))))
        val thirteen = List(13) { CustomDriver("k11mch1", "v$it") }
        assertTrue(SetupIssue.TooManyDrivers in issues(complete.copy(drivers = thirteen)))
        assertEquals(emptyList(), issues(complete.copy(drivers = thirteen.take(MAX_RUNS))))
        assertEquals(emptyList(), issues(complete.copy(drivers = listOf(k11, purple))))
    }

    @Test
    fun keepsTheTargetAboveZeroAndAtMostTheRefreshRate() {
        assertTrue(SetupIssue.TargetRange in issues(complete.copy(targetFps = 0.0)))
        assertTrue(SetupIssue.TargetRange in issues(complete.copy(targetFps = 121.0)))
        assertEquals(emptyList(), issues(complete.copy(targetFps = 120.0)))
    }

    @Test
    fun picksAPlayerUnderAConsoleAndKeepsOrClearsTheGame() {
        val eden = playerChoices(catalog).first { it.player.id == "eden-duo" }
        val azahar = playerChoices(catalog).first { it.player.id == "azahar" }
        val picked = complete.withPlayer(eden)
        assertEquals("switch", picked.console)
        assertEquals("tears-of-the-kingdom", picked.game)
        assertEquals(null, picked.withPlayer(azahar).game)
        assertEquals("3ds", picked.withPlayer(azahar).console)
        assertEquals(null, Setup(game = "tears-of-the-kingdom").withPlayer(eden).game)
    }

    @Test
    fun asksForAGameWhenASavedSetupNamesTheNativePortAsItsGame() {
        val saved = Setup(console = "switch", player = "peanuts-native", game = "peanuts-native")
        assertTrue(SetupIssue.PickGame in issues(saved))
    }

    @Test
    fun keepsTheGameWhenANativePortTakesOverOnTheSameConsole() {
        val port = catalog.player("peanuts-native")
        val switch = catalog.consoles.first { it.id == "switch" }
        val eden = playerChoices(catalog).first { it.player.id == "eden-duo" }
        val picked = Setup().withPlayer(eden).copy(game = "super-mario-odyssey")
        assertEquals("super-mario-odyssey", picked.withPlayer(PlayerChoice(switch, port)).game)
        assertEquals(null, Setup().withPlayer(PlayerChoice(switch, port)).game)
    }

    @Test
    fun togglesADriverInAndOut() {
        val added = complete.toggle(purple)
        assertEquals(listOf(StockPick, k11, purple), added.drivers)
        assertEquals(listOf(StockPick, purple), added.toggle(k11).drivers)
    }

    @Test
    fun shufflesTheRunOrder() {
        val drivers = listOf(StockDriver("V@0762.10"), k11, purple)
        val order = runOrder(drivers, Random(1))
        assertEquals(drivers.toSet(), order.toSet())
        assertEquals(drivers.size, order.size)
        assertEquals(9, estimateMinutes(3))
    }
}
