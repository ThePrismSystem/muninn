package io.github.theprismsystem.muninn.session

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameSearchTest {
    private val catalog = sampleCatalog()
    private val eden = catalog.player("eden-duo")

    private fun ids(
        query: String,
        player: String = "eden-duo",
        limit: Int = 50,
    ) = searchGames(catalog, "switch", catalog.player(player), query, limit).map { it.id }

    @Test
    fun matchesEveryWordInAnyCase() {
        assertEquals(listOf("tears-of-the-kingdom"), ids("tears"))
        assertEquals(listOf("tears-of-the-kingdom"), ids("KINGDOM tears"))
        assertEquals(emptyList(), ids("tears zelda"))
    }

    @Test
    fun putsTitlesThatStartWithTheQueryFirst() {
        val found = ids("mario")
        assertEquals("mario-kart-8-deluxe", found.first())
        assertTrue("super-mario-odyssey" in found)
    }

    @Test
    fun givesANativePortOnlyItsOwnGame() {
        assertEquals(listOf("peanuts-native"), ids("", player = "peanuts-native"))
        assertEquals(listOf("peanuts-native"), ids("anything", player = "peanuts-native"))
    }

    @Test
    fun neverGivesAnEmulatorANativePort() {
        assertTrue("peanuts-native" !in searchGames(catalog, "switch", eden, "", 1000).map { it.id })
    }

    @Test
    fun listsTheConsolesGamesAlphabeticallyForAnEmptyQueryUpToTheLimit() {
        val all = searchGames(catalog, "switch", eden, "", 1000).map { it.title }
        assertEquals(all.sortedBy { it.lowercase() }, all)
        assertEquals(3, ids("", limit = 3).size)
    }
}
