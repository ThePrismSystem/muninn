package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.CatalogGame
import io.github.theprismsystem.muninn.data.fixture
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayedTitleTest {
    private val base = sampleCatalog()
    private val template = base.players.first()
    private val peanuts = template.copy(id = "peanuts-native", consoles = listOf("switch"))
    private val banana = template.copy(id = "banana-native", consoles = listOf("switch-2"))
    private val asterwake = template.copy(id = "asterwake", consoles = listOf("switch-2", "switch"))
    private val cemu = template.copy(id = "cemu", consoles = listOf("wii-u"))
    private val catalog =
        base.copy(
            games =
                listOf(
                    CatalogGame("mario-kart-8-deluxe", "Mario Kart 8 Deluxe", "switch"),
                    CatalogGame("sonic-x-shadow-generations", "Sonic x Shadow Generations", "switch"),
                    CatalogGame("sonic-x-shadow-generations-2", "SONIC X SHADOW GENERATIONS", "switch"),
                    CatalogGame("game-name", "Game Name", "switch"),
                    CatalogGame("pokemon-pokopia", "Pokémon Pokopia", "switch-2"),
                    CatalogGame("wind-waker-hd", "The Legend of Zelda: The Wind Waker HD", "wii-u"),
                ),
        )

    @Test
    fun readsTheGameLine() {
        assertEquals(
            PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000"),
            readinessTitle(fixture("played/readiness-switch.txt")),
        )
        assertEquals(
            PlayedTitle("Pokémon Legends: Z-A", "0100F43008C44000"),
            readinessTitle("Game: Pokémon Legends: Z-A 0100F43008C44000 (start-up check)\n"),
        )
    }

    @Test
    fun skipsAReportWithoutAGame() {
        assertNull(readinessTitle("nxnative readiness report\nGPU: Adreno\n"))
        assertNull(readinessTitle("Game: Mario Kart 8 Deluxe (start-up check)\n"))
        assertNull(readinessTitle("Game: Mario Kart 8 Deluxe 010015200002200 (start-up check)\n"))
    }

    @Test
    fun readsCemusTitles() {
        assertEquals(
            listOf(
                PlayedTitle("THE LEGEND OF ZELDA The Wind Waker HD", "0005000010143500"),
                PlayedTitle("Mario & Sonic at the Rio 2016 Olympic Games", "00050000101C4C00"),
            ),
            cemuTitles(fixture("played/title_list_cache.xml")),
        )
        assertEquals(emptyList(), cemuTitles("<title_list>\n</title_list>"))
    }

    @Test
    fun namesTheConsoleFromTheTitleId() {
        assertEquals("switch", titleConsole("0100152000022000", asterwake))
        assertEquals("switch-2", titleConsole("0400A3A01EE4C000", asterwake))
        assertEquals("switch", titleConsole("0100152000022000", peanuts))
        assertNull(titleConsole("0400A3A01EE4C000", peanuts))
        assertNull(titleConsole("0100152000022000", banana))
        assertEquals("wii-u", titleConsole("0005000010143500", cemu))
        assertNull(titleConsole("0700000000000000", asterwake))
    }

    @Test
    fun matchesNothingByATitleWithoutLatinLetters() {
        val kanji = catalog.copy(games = catalog.games + CatalogGame("zelda-jp", "ゼルダの伝説", "switch"))
        assertEquals(listOf(null), matchTitles(listOf(PlayedTitle("ポケモン", "0100000000000002")), peanuts, kanji))
    }

    @Test
    fun matchesTitlesByNormalizedName() {
        val titles =
            listOf(
                PlayedTitle("SONIC X SHADOW GENERATIONS", "01005EA01C0FC000"),
                PlayedTitle("Pokemon Pokopia", "0400A3A01EE4C000"),
                PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000"),
                PlayedTitle("Unknown Game", "0100000000000000"),
                PlayedTitle("Game™ Name", "0100000000000001"),
                PlayedTitle("Mario Kart 8 Deluxe", "0700000000000000"),
            )
        assertEquals(
            listOf("sonic-x-shadow-generations", "pokemon-pokopia", "mario-kart-8-deluxe", null, "game-name", null),
            matchTitles(titles, asterwake, catalog),
        )
        // Peanuts Native runs no Switch 2 games, so its 0400 title matches nothing.
        assertEquals(listOf(null), matchTitles(titles.subList(1, 2), peanuts, catalog))
        assertEquals(
            listOf("wind-waker-hd", null),
            matchTitles(cemuTitles(fixture("played/title_list_cache.xml")), cemu, catalog),
        )
        assertEquals(emptyList(), matchTitles(emptyList(), cemu, catalog))
    }

    @Test
    fun normalizesTitles() {
        assertEquals("pokemonlegendsza", normalizedTitle("Pokémon Legends: Z-A"))
        assertEquals("gamename", normalizedTitle("Game™ Name®"))
    }
}
