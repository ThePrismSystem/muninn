package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GameDriverResult
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.ResultsData
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEARS = "tears-of-the-kingdom"
private const val ODYSSEY = "super-mario-odyssey"
private val GROUP = GpuGroup.ADRENO_740

private fun compare(
    game: String,
    data: ResultsData = sample,
): CompareView = checkNotNull(compareView(data, GROUP, "switch", game, UTC)) { "nobody has $game" }

/** The sample with one player's drivers in one game changed. */
private fun withDrivers(
    player: String,
    game: String,
    change: (GameDriverResult) -> GameDriverResult,
) = sample.copy(
    dataset =
        sample.dataset.copy(
            results =
                sample.dataset.results.map { result ->
                    if (result.player != player || result.gpuGroup != GROUP) result else changed(result, game, change)
                },
        ),
)

private fun changed(
    result: PlayerResult,
    game: String,
    change: (GameDriverResult) -> GameDriverResult,
) = result.copy(
    games = result.games.map { if (it.game == game) it.copy(drivers = it.drivers.map(change)) else it },
)

private fun line(
    game: String,
    data: ResultsData = sample,
): String = gameChoices(data, GROUP, "switch").let { it.shared + it.single }.single { it.game == game }.line

class CompareViewTest {
    @Test
    fun ordersThePlayersByTheirBestDriversFrameRate() {
        val view = compare(TEARS)
        assertEquals("Tears of the Kingdom", view.title)
        assertEquals("Switch · Adreno 740", view.breadcrumb)
        assertEquals("Average fps with each player's best driver · Vulkan · updated 11 Dec 2026, 03:00", view.meta)
        assertEquals(listOf("asterwake", "eden-duo", "cherry-native"), view.players.map { it.player })
        val first = view.players.first()
        assertEquals("Asterwake", first.name)
        assertEquals(PlayerKind.NATIVE_PORT, first.kind)
        assertEquals("Mr. Purple Turnip T22 · 4\u00A0devices", first.caption)
        assertEquals("35.1", first.averageFps)
        assertEquals("28.1", first.onePercentLowFps)
        assertEquals("1.5", first.stuttersPerMinute)
        assertTrue(first.ranked)
        assertEquals(listOf(true, false, false), view.players.map { it.leads })
    }

    @Test
    fun listsAPlayerWithoutEnoughDevicesLastWithWhatItNeeds() {
        val fast = compare(TEARS, withDrivers("cherry-native", TEARS) { it.copy(averageFps = 59.0) })
        val last = fast.players.last()
        assertEquals("cherry-native", last.player)
        assertEquals(false, last.ranked)
        assertEquals("Stock · needs 2\u00A0more devices · unverified", last.caption)
        assertEquals("59.0", last.averageFps)
        assertEquals("n/a", last.onePercentLowFps)
        assertEquals("asterwake", fast.players.single { it.leads }.player)
    }

    @Test
    fun usesStockWhenNothingBeatsIt() {
        val peanuts = compare(ODYSSEY).players.single { it.player == "peanuts-native" }
        assertEquals("Stock · 4\u00A0devices", peanuts.caption)
        assertEquals("30.0", peanuts.averageFps)
        assertTrue(peanuts.ranked)
    }

    @Test
    fun hasNoLeaderOnAnExactTie() {
        val view = compare(ODYSSEY)
        assertEquals(listOf("eden-duo", "asterwake", "peanuts-native"), view.players.map { it.player })
        assertTrue(view.players.none { it.leads })
    }

    @Test
    fun letsTheOnePercentLowDecideAtTheSameFrameRate() {
        val view = compare(ODYSSEY, withDrivers("asterwake", ODYSSEY) { it.copy(onePercentLowFps = 27.8) })
        assertEquals("asterwake", view.players.single { it.leads }.player)
        assertEquals("asterwake", view.players.first().player)
    }

    @Test
    fun comparesFrameRatesAsTheyReadOnScreen() {
        val closer = withDrivers("asterwake", ODYSSEY) { it.copy(averageFps = it.averageFps?.plus(0.01)) }
        val view = compare(ODYSSEY, closer)
        assertEquals("34.5", view.players[1].averageFps)
        assertTrue(view.players.none { it.leads })
    }

    @Test
    fun putsAnUnknownOnePercentLowAfterAKnownOne() {
        val view = compare(ODYSSEY, withDrivers("eden-duo", ODYSSEY) { it.copy(onePercentLowFps = null) })
        assertEquals("asterwake", view.players.first().player)
        assertEquals("asterwake", view.players.single { it.leads }.player)
    }

    @Test
    fun keepsAPlayerWhoseEveryRunCrashed() {
        val crashed =
            compare(
                TEARS,
                withDrivers("cherry-native", TEARS) {
                    it.copy(averageFps = null, onePercentLowFps = null, percent = null, flagged = true)
                },
            )
        val last = crashed.players.last()
        assertEquals("cherry-native", last.player)
        assertNull(last.averageFps)
        assertEquals("No frame rate yet", last.caption)
        assertEquals(false, last.flagged)
    }

    @Test
    fun picksAnUnrankedPlayersFastestDriverThatIsntFlagged() {
        val flagged = withDrivers("cherry-native", TEARS) { it.copy(flagged = it.driver == K) }
        val row = compare(TEARS, flagged).players.last()
        assertEquals("28.5", row.averageFps)
        assertEquals(false, row.flagged)
        val all = compare(TEARS, withDrivers("cherry-native", TEARS) { it.copy(flagged = true) }).players.last()
        assertEquals("29.6", all.averageFps)
        assertTrue(all.flagged)
    }

    @Test
    fun treatsABestDriverWithoutAFrameRateAsUnranked() {
        val data = withDrivers("asterwake", TEARS) { if (it.isStock) it else it.copy(averageFps = null) }
        val row = compare(TEARS, data).players.single { it.player == "asterwake" }
        assertEquals(false, row.ranked)
        assertEquals("30.0", row.averageFps)
    }

    @Test
    fun saysWhenAnUnrankedDriverIsForAnotherGpuOrOnlyWaitingForItsRank() {
        val other =
            withDrivers("cherry-native", TEARS) { it.copy(driver = "whitebelyash-turnip-ci@v1", forThisGpu = false) }
        val built = compare(TEARS, other).players.single { it.player == "cherry-native" }.caption
        assertTrue("built for Adreno 8xx, not ranked here" in built, built)
        val waiting = withDrivers("cherry-native", TEARS) { it.copy(devices = 3) }
        val caption = compare(TEARS, waiting).players.single { it.player == "cherry-native" }.caption
        assertTrue("not ranked yet" in caption, caption)
    }

    @Test
    fun labelsAMaintainerTestedDriver() {
        val tested = withDrivers("asterwake", TEARS) { it.copy(maintainerTested = true) }
        assertEquals(
            "Mr. Purple Turnip T22 · 4\u00A0devices · maintainer-tested",
            compare(TEARS, tested).players.single { it.player == "asterwake" }.caption,
        )
    }

    @Test
    fun carriesEachPlayersTopRun() {
        val players = compare(TEARS).players
        assertEquals("37.2", assertNotNull(players.first().topRun).averageFps)
        val azahar = assertNotNull(compareView(sample, GROUP, "3ds", "pokemon-x", UTC))
        assertNull(azahar.players.single().topRun)
    }

    @Test
    fun isNullForAGameNobodyHas() {
        assertNull(compareView(sample, GROUP, "switch", "pokemon-x", UTC))
        assertNull(compareView(sample, GpuGroup.ADRENO_650, "switch", ODYSSEY, UTC))
    }
}

class GameChoicesTest {
    @Test
    fun listsSharedGamesThenGamesOnePlayerHasEachByTitle() {
        val choices = gameChoices(sample, GROUP, "switch")
        assertEquals(listOf(ODYSSEY, TEARS), choices.shared.map { it.game })
        assertEquals(28, choices.single.size)
        assertEquals(choices.single.map { it.title }.sorted(), choices.single.map { it.title })
        assertEquals("Super Mario Odyssey", choices.shared.first().title)
    }

    @Test
    fun saysWhoLeads() {
        assertEquals("3\u00A0players · Asterwake leads at 35.1\u00A0fps", line(TEARS))
        assertEquals("3\u00A0players · tied at 34.5\u00A0fps", line(ODYSSEY))
    }

    @Test
    fun saysWhenOnlyOnePlayerOrNobodyIsRanked() {
        val one = withDrivers("asterwake", TEARS) { it.copy(ranked = false) }
        assertEquals("3\u00A0players · only Eden Duo is ranked", line(TEARS, one))
        val unranked = one.dataset.results.map { changed(it, TEARS) { entry -> entry.copy(ranked = false) } }
        val none = one.copy(dataset = one.dataset.copy(results = unranked))
        assertEquals("3\u00A0players · not ranked yet", line(TEARS, none))
    }

    @Test
    fun namesTheOnePlayerAGameHas() {
        assertEquals("Eden Duo · 34.5\u00A0fps", line("xenoblade-chronicles-3"))
        val unranked = withDrivers("eden-duo", "xenoblade-chronicles-3") { it.copy(ranked = false) }
        assertEquals("Eden Duo · not ranked yet", line("xenoblade-chronicles-3", unranked))
        val crashed = withDrivers("eden-duo", "xenoblade-chronicles-3") { it.copy(averageFps = null) }
        assertEquals("Eden Duo · no frame rate yet", line("xenoblade-chronicles-3", crashed))
    }

    @Test
    fun isEmptyForAConsoleWithoutResults() {
        val none = gameChoices(sample, GpuGroup.ADRENO_650, "3ds")
        assertTrue(none.shared.isEmpty() && none.single.isEmpty())
    }
}
