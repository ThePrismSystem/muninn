package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.PlayedTitle
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.sampleCatalog
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GamesCopyTest {
    @Test
    fun focusesYourGamesOnlyFromTheSearch() {
        assertEquals(PickerFocus.YOURS, pickerFocus(first = true, yours = true, onSearch = false))
        assertEquals(PickerFocus.SEARCH, pickerFocus(first = true, yours = false, onSearch = false))
        // The list arrived after the picker opened.
        assertEquals(PickerFocus.YOURS, pickerFocus(first = false, yours = true, onSearch = true))
        assertNull(pickerFocus(first = false, yours = true, onSearch = false))
        assertNull(pickerFocus(first = false, yours = false, onSearch = true))
    }

    private val catalog = sampleCatalog()
    private val mario = PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000")
    private val xeno = PlayedTitle("Xenoblade Chronicles 3", "010074F013262000")
    private val odd = PlayedTitle("Unknown Game", "0100000000000000")
    private val played =
        PlayedGames(
            "peanuts-native",
            listOf(xeno, odd, mario),
            listOf("xenoblade-chronicles-3", null, "mario-kart-8-deluxe"),
        )
    private val setup = Setup(console = "switch", player = "peanuts-native")

    @Test
    fun listsTheMatchedGamesInTheOrderRead() {
        assertEquals(
            listOf("xenoblade-chronicles-3", "mario-kart-8-deluxe"),
            yourGameRows(played, setup, catalog).map { it.id },
        )
    }

    @Test
    fun listsNothingForAnotherPlayerOrConsole() {
        assertEquals(emptyList(), yourGameRows(played, setup.copy(player = "eden-duo"), catalog))
        assertEquals(emptyList(), yourGameRows(played, setup.copy(console = "3ds"), catalog))
        assertEquals(emptyList(), yourGameRows(null, setup, catalog))
        assertEquals(emptyList(), yourGameRows(PlayedGames("peanuts-native", emptyList(), emptyList()), setup, catalog))
    }

    @Test
    fun listsWhatEachTitleMatched() {
        assertEquals(
            listOf(
                DebugLine("Player", "peanuts-native"),
                DebugLine("Xenoblade Chronicles 3 010074F013262000", "Xenoblade Chronicles 3", mono = false),
                DebugLine("Unknown Game 0100000000000000", "No match", mono = false),
                DebugLine("Mario Kart 8 Deluxe 0100152000022000", "Mario Kart 8 Deluxe", mono = false),
            ),
            gamesLines(played, catalog),
        )
        assertEquals(listOf(DebugLine("Your games", "Not read", mono = false)), gamesLines(null, catalog))
        assertEquals(
            listOf(DebugLine("Player", "eden-duo"), DebugLine("Your games", "None listed", mono = false)),
            gamesLines(PlayedGames("eden-duo", emptyList(), emptyList()), catalog),
        )
    }
}
