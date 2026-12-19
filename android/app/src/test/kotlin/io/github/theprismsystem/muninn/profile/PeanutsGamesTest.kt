package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.Descriptors
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ADRENO_650 = 0x06050001

class PeanutsGamesTest {
    @Test
    fun doomCapsEveryDriverOnThe740ButOnlyTurnipLosesQueriesAndPreambles() {
        val stock = work(thorStock, "doom-eternal")
        assertEquals(30, stock.targetFps)
        assertEquals(300, stock.occlusionQueriesPerFrame)
        assertEquals(emptyMap(), stock.environment)
        val turnip = work(thorTurnip, "doom-eternal")
        assertEquals(30, turnip.targetFps)
        assertEquals(0, turnip.occlusionQueriesPerFrame)
        assertEquals("nopreamble", turnip.environment["IR3_SHADER_DEBUG"])
        val elsewhere = work(thorTurnip.copy(deviceId = ADRENO_650), "doom-eternal")
        assertEquals(60, elsewhere.targetFps)
        assertEquals(300, elsewhere.occlusionQueriesPerFrame)
    }

    @Test
    fun fiveGamesTurnBackgroundPipelinesOff() {
        val off =
            listOf(
                "master-detective-archives-rain-code",
                "outer-wilds",
                "no-more-heroes-3",
                "europa",
                "triangle-strategy",
            )
        off.forEach { game ->
            assertEquals(0, work(thorStock, game).backgroundCompileThreads, game)
            assertEquals(0, work(thorTurnip, game).backgroundCompileThreads, game)
        }
        assertEquals(2, work(thorStock, "sonic-x-shadow-generations").backgroundCompileThreads)
    }

    @Test
    fun pushDescriptorsGoOnlyOnOldQualcomm() {
        assertEquals(Descriptors.SETS_PER_DRAW, work(thorStock, "tales-of-eternia-remastered").descriptors)
        assertEquals(Descriptors.SETS_PER_DRAW, work(thorStock, "red-dead-redemption").descriptors)
        assertEquals(Descriptors.PUSH, work(qualcomm840Package, "tales-of-eternia-remastered").descriptors)
        assertEquals(Descriptors.PUSH, work(thorTurnip, "tales-of-eternia-remastered").descriptors)
    }

    @Test
    fun trailsSkipsThePresentWaitOnlyOnThatTurnipOnA650() {
        val game = "trails-in-the-sky-2nd-chapter"
        val that = thorTurnip.copy(deviceId = ADRENO_650, driverVersion = 0x06802063L)
        assertFalse(work(that, game).presentWaitsWithHostTimeline)
        assertTrue(work(thorTurnip.copy(driverVersion = 0x06802063L), game).presentWaitsWithHostTimeline)
        assertTrue(work(thorTurnip.copy(deviceId = ADRENO_650), game).presentWaitsWithHostTimeline)
    }

    @Test
    fun suggestionsAreNotesNotWork() {
        assertEquals(work(thorStock, "sonic-x-shadow-generations"), work(thorStock, "metroid-prime-remastered"))
        assertEquals(
            listOf("Peanuts suggests Turnip for this game whenever Qualcomm's driver is in use"),
            PeanutsProfile.notes("metroid-prime-remastered", qualcomm840Package),
        )
        assertEquals(emptyList(), PeanutsProfile.notes("metroid-prime-remastered", thorTurnip))
    }

    @Test
    fun seaOfStarsNotesOnlyOldQualcomm() {
        assertEquals(
            listOf("Peanuts suggests Turnip for this game whenever Qualcomm's driver before 512.800 is in use"),
            PeanutsProfile.notes("sea-of-stars", thorStock),
        )
        assertEquals(emptyList(), PeanutsProfile.notes("sea-of-stars", qualcomm840Package))
    }

    @Test
    fun triangleStrategyHasItsRuleAndItsNote() {
        assertEquals(0, work(thorStock, "triangle-strategy").backgroundCompileThreads)
        assertEquals(1, PeanutsProfile.notes("triangle-strategy", thorStock).size)
    }

    @Test
    fun pokemonsNoteNamesTheDriver() {
        assertEquals(
            listOf("Peanuts suggests Turnip for this game with Qualcomm's driver 512.676.53 on the Adreno 740"),
            PeanutsProfile.notes("pokemon-legends-z-a", thorStock),
        )
        assertEquals(emptyList(), PeanutsProfile.notes("pokemon-legends-z-a", qualcomm840Package))
    }

    @Test
    fun everyRowNamesACatalogGame() {
        val catalog = File("../../catalog/games/switch.json").readText()
        PEANUTS_GAMES.forEach { row -> assertTrue("\"id\": \"${row.catalogId}\"" in catalog, row.catalogId) }
    }

    @Test
    fun everyRowHasASwitchTitleId() =
        PEANUTS_GAMES.forEach { row -> assertTrue(Regex("0100[0-9A-F]{12}").matches(row.titleId), row.catalogId) }

    @Test
    fun aGameWithoutRowsGetsTheDefaults() {
        assertEquals(emptyList(), PeanutsProfile.notes("sonic-x-shadow-generations", thorStock))
        assertEquals(emptyList(), PeanutsProfile.notes(null, thorStock))
        assertEquals(work(thorStock, null), work(thorStock, "sonic-x-shadow-generations"))
    }
}
