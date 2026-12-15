package io.github.theprismsystem.muninn.session

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameSearchTest {
    private val catalog = sampleCatalog()

    private fun ids(
        query: String,
        limit: Int = 50,
    ) = searchGames(catalog, "switch", query, limit).map { it.id }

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
    fun listsTheConsolesGamesAlphabeticallyForAnEmptyQueryUpToTheLimit() {
        val all = searchGames(catalog, "switch", "", 1000).map { it.title }
        assertEquals(all.sortedBy { it.lowercase() }, all)
        assertEquals(3, ids("", limit = 3).size)
    }
}
