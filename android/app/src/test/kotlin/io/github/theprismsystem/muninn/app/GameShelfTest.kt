package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.GameLibrary
import io.github.theprismsystem.muninn.results.sample
import io.github.theprismsystem.muninn.session.PlayedTitle
import io.github.theprismsystem.muninn.session.Setup
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class GameShelfTest {
    private val listed = mutableMapOf<String, List<PlayedTitle>>()
    private val holds = mutableMapOf<String, CompletableDeferred<Unit>>()
    private val calls = mutableListOf<String>()
    private val library =
        GameLibrary { player ->
            calls += player.id
            holds[player.id]?.await()
            listed[player.id].orEmpty()
        }
    private val mario = PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000")
    private val peanuts = Setup(console = "switch", player = "peanuts-native")

    private fun TestScope.shelf(state: MutableStateFlow<SessionState>) =
        GameShelf(library, StandardTestDispatcher(testScheduler), this, state)

    @Test
    fun listsTheOwnersGamesForThePickedPlayer() =
        runTest {
            listed["peanuts-native"] = listOf(mario)
            val state = MutableStateFlow(SessionState(data = sample, setup = peanuts))
            shelf(state).refresh()
            advanceUntilIdle()
            assertEquals(
                listOf("mario-kart-8-deluxe"),
                yourGameRows(state.value.played, peanuts, sample.catalog).map { it.id },
            )
        }

    @Test
    fun dropsALateAnswerForAnotherPlayer() =
        runTest {
            listed["peanuts-native"] = listOf(mario)
            val late = CompletableDeferred<Unit>().also { holds["peanuts-native"] = it }
            val state = MutableStateFlow(SessionState(data = sample, setup = peanuts))
            val shelf = shelf(state)
            shelf.refresh()
            advanceUntilIdle()
            state.update { it.copy(setup = it.setup.copy(player = "eden-duo")) }
            shelf.refresh()
            advanceUntilIdle()
            late.complete(Unit)
            advanceUntilIdle()
            assertEquals("eden-duo", state.value.played?.player)
        }

    @Test
    fun readsOncePerPlayer() =
        runTest {
            listed["peanuts-native"] = listOf(mario)
            val state = MutableStateFlow(SessionState(data = sample, setup = peanuts))
            val shelf = shelf(state)
            shelf.refresh()
            shelf.refresh()
            advanceUntilIdle()
            state.update { it.copy(setup = it.setup.copy(game = "mario-kart-8-deluxe")) }
            shelf.refresh()
            advanceUntilIdle()
            assertEquals(listOf("peanuts-native"), calls)
        }

    @Test
    fun readsAgainWhenNothingCameBack() =
        runTest {
            // Shizuku wasn't running when the player was picked.
            val state = MutableStateFlow(SessionState(data = sample, setup = peanuts))
            val shelf = shelf(state)
            shelf.refresh()
            advanceUntilIdle()
            listed["peanuts-native"] = listOf(mario)
            shelf.refresh()
            advanceUntilIdle()
            assertEquals(listOf("peanuts-native", "peanuts-native"), calls)
            assertEquals(listOf(mario), state.value.played?.titles)
        }

    @Test
    fun readsNothingWithoutAPlayerOrACatalog() =
        runTest {
            shelf(MutableStateFlow(SessionState(setup = peanuts))).refresh()
            shelf(MutableStateFlow(SessionState(data = sample, setup = Setup(console = "switch")))).refresh()
            advanceUntilIdle()
            assertEquals(emptyList(), calls)
        }
}
