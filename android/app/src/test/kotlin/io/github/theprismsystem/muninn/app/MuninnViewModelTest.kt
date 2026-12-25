package io.github.theprismsystem.muninn.app

import androidx.lifecycle.SavedStateHandle
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.FetchResult
import io.github.theprismsystem.muninn.data.Fetcher
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.SampleSource
import io.github.theprismsystem.muninn.data.fixture
import io.github.theprismsystem.muninn.results.K
import io.github.theprismsystem.muninn.results.P
import io.github.theprismsystem.muninn.results.eden
import io.github.theprismsystem.muninn.results.gameView
import io.github.theprismsystem.muninn.results.sample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val CHECKED: Instant = Instant.parse("2026-12-11T09:00:00Z")
private val SWITCH = Screen.Consoles("switch")
private val EDEN = Screen.Player("switch", "eden-duo")
private val PEANUTS = Screen.Player("switch", "peanuts-native")
private val ASTERWAKE = Screen.Player("switch", "asterwake")
private val CHERRY = Screen.Player("switch", "cherry-native")
private val XENOBLADE = Screen.Game("switch", "eden-duo", "xenoblade-chronicles-3")
private val WITCHER = Screen.Game("switch", "eden-duo", "witcher-3")

@OptIn(ExperimentalCoroutinesApi::class)
class MuninnViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    /** What the fake server answers for each file; a missing name fails as unreachable. */
    private val served =
        mutableMapOf(
            "dataset.json" to fixture("sample/dataset.json"),
            "catalog.json" to fixture("sample/catalog.json"),
        )
    private val fetched = mutableListOf<String>()

    /** Answers every request that sends an ETag with Not Modified. */
    private var unchanged = false
    private val fetcher =
        Fetcher { url, etag ->
            val name = url.substringAfterLast('/')
            fetched += name
            when {
                unchanged && etag != null -> FetchResult.NotModified
                else -> served[name]?.let { FetchResult.Fetched(it, "\"$name\"") } ?: FetchResult.Failed("offline")
            }
        }

    @Before
    fun main() = Dispatchers.setMain(dispatcher)

    @After
    fun reset() = Dispatchers.resetMain()

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    private fun live() =
        LiveSource(fetcher, folder.root, "https://data.test/data/", Clock.fixed(CHECKED, ZoneOffset.UTC), dispatcher)

    private fun model(
        settings: Settings = InMemorySettings(),
        sampleSource: SampleSource? = null,
        detected: GpuGroup? = GpuGroup.ADRENO_740,
        saved: SavedStateHandle = SavedStateHandle(),
    ) = MuninnViewModel(live(), sampleSource, settings, detected, ResultsEnv(ZoneOffset.UTC, dispatcher, saved)).also {
        settle()
    }

    /** Fills the cache the way an earlier launch would have. */
    private fun cacheTheSample() {
        model()
        fetched.clear()
    }

    private fun MuninnViewModel.acts(vararg actions: Action) =
        apply {
            actions.forEach(::act)
            settle()
        }

    private val MuninnViewModel.now get() = state.value

    @Test
    fun loadsThenShowsLiveResults() {
        val loading =
            MuninnViewModel(
                live(),
                null,
                InMemorySettings(),
                null,
                ResultsEnv(ZoneOffset.UTC, dispatcher, SavedStateHandle()),
            )
        assertEquals(DataState.Loading, loading.now.data)
        settle()
        assertEquals(DataState.Ready(sample, sample = false, lastChecked = CHECKED, failure = null), loading.now.data)
        assertEquals(listOf(Screen.Consoles(null)), loading.now.stack)
    }

    @Test
    fun showsAFailureWhenOfflineWithNoCache() {
        served.clear()
        assertEquals(DataState.Failed(Failure.UNREACHABLE), model().now.data)
    }

    @Test
    fun keepsCachedResultsWhenTheRefreshFails() {
        cacheTheSample()
        served.clear()
        assertEquals(
            DataState.Ready(sample, sample = false, lastChecked = CHECKED, failure = Failure.UNREACHABLE),
            model().now.data,
        )
    }

    @Test
    fun triesAgainAfterAFailure() {
        served.remove("catalog.json")
        val vm = model()
        served["catalog.json"] = fixture("sample/catalog.json")
        assertIs<DataState.Ready>(vm.acts(Action.Refresh).now.data)
    }

    @Test
    fun clearsTheFailureWhenACheckSucceeds() {
        cacheTheSample()
        val saved = served.toMap()
        served.clear()
        val vm = model()
        served += saved
        assertEquals(null, (vm.acts(Action.Refresh).now.data as DataState.Ready).failure)
    }

    @Test
    fun showsTheCacheWhenTheServerHasNothingNewer() {
        cacheTheSample()
        unchanged = true
        val vm = model()
        assertEquals(listOf("dataset.json", "catalog.json"), fetched)
        assertEquals(DataState.Ready(sample, sample = false, lastChecked = CHECKED, failure = null), vm.now.data)
    }

    @Test
    fun saysWhenTheDataNeedsANewerApp() {
        served["dataset.json"] = """{"formatVersion": 2}"""
        assertEquals(DataState.Failed(Failure.NEWER_FORMAT), model().now.data)
    }

    @Test
    fun readsTheSampleByDefaultWhenTheBuildHasOne() {
        val vm = model(sampleSource = SampleSource(::fixture))
        assertEquals(DataState.Ready(sample, sample = true, lastChecked = null, failure = null), vm.now.data)
        assertEquals(true, vm.now.useSample)
        assertEquals(emptyList(), fetched)
    }

    @Test
    fun switchesBetweenTheSampleAndLiveData() {
        val settings = InMemorySettings()
        val vm = model(settings, SampleSource(::fixture)).acts(Action.UseSample(false))
        assertEquals(false, settings.useSample)
        assertEquals(false, vm.now.useSample)
        assertEquals(DataState.Ready(sample, sample = false, lastChecked = CHECKED, failure = null), vm.now.data)
        assertEquals(true, (vm.acts(Action.UseSample(true)).now.data as DataState.Ready).sample)
    }

    @Test
    fun staysOnTheDataScreenWhenLiveDataLacksThePlayerUnderIt() {
        served["dataset.json"] = fixture("empty/dataset.json")
        val settings = InMemorySettings(lastViewed = "switch" to "eden-duo")
        val vm = model(settings, SampleSource(::fixture)).acts(Action.RailData, Action.UseSample(false))
        assertEquals(listOf(Screen.Consoles(null), Screen.Data), vm.now.stack)
        assertEquals(listOf(Screen.Consoles(null)), vm.acts(Action.RailResults).now.stack)
    }

    @Test
    fun ignoresTheSampleSwitchWithoutASample() {
        val vm = model().acts(Action.UseSample(true))
        assertEquals(false, vm.now.useSample)
        assertEquals(false, (vm.now.data as DataState.Ready).sample)
    }

    @Test
    fun defaultsToAdreno740OnAnUnknownChip() {
        assertEquals(GpuGroup.ADRENO_740, model(detected = null).now.group)
    }

    @Test
    fun prefersTheSavedGroupToTheDetectedOne() {
        assertEquals(GpuGroup.ADRENO_650, model(detected = GpuGroup.ADRENO_650).now.group)
        assertEquals(
            GpuGroup.ADRENO_740,
            model(InMemorySettings(group = GpuGroup.ADRENO_740), detected = GpuGroup.ADRENO_650).now.group,
        )
    }

    @Test
    fun opensOnTheLastPlayerViewed() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo"))
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
        assertEquals(K, vm.now.focusedDriver)
    }

    @Test
    fun opensTheConsolesWhenTheLastPlayerIsGone() {
        assertEquals(listOf(Screen.Consoles(null)), model(InMemorySettings(lastViewed = "switch" to "gone")).now.stack)
    }

    @Test
    fun returnsToTheConsolesWhenARefreshDropsThePlayerOnScreen() {
        cacheTheSample()
        served["dataset.json"] = fixture("empty/dataset.json")
        assertEquals(
            listOf(Screen.Consoles(null)),
            model(InMemorySettings(lastViewed = "switch" to "eden-duo")).now.stack,
        )
    }

    @Test
    fun keepsRecordAndDebugInfoWhenARefreshDropsThePlayerUnderThem() {
        val settings = InMemorySettings(lastViewed = "switch" to "eden-duo")
        val record = model(settings).acts(Action.RailRecord)
        val debug = model(settings).acts(Action.RailData, Action.Open(Screen.Debug))
        val device = model(settings).acts(Action.Open(Screen.Device))
        served["dataset.json"] = fixture("empty/dataset.json")
        assertEquals(listOf(Screen.Consoles(null), Screen.Record), record.acts(Action.Refresh).now.stack)
        assertEquals(listOf(Screen.Consoles(null), Screen.Device), device.acts(Action.Refresh).now.stack)
        assertEquals(listOf(Screen.Consoles(null), Screen.Data, Screen.Debug), debug.acts(Action.Refresh).now.stack)
    }

    @Test
    fun opensTheSameScreensAfterTheProcessIsKilled() {
        val saved = SavedStateHandle()
        model(saved = saved).acts(Action.SelectConsole("switch"), Action.Open(PEANUTS), Action.RailRecord)
        assertEquals(listOf(SWITCH, PEANUTS, Screen.Record), model(saved = saved).now.stack)
    }

    @Test
    fun opensTheConsolesWhenTheSavedScreensNoLongerRead() {
        val missingAField =
            listOf("Consoles", "Player", "Game", "ConsoleGames", "Compare", "Games").map {
                """[{"type":"io.github.theprismsystem.muninn.app.Screen.$it"}]"""
            }
        for (stored in listOf("[]", "not json") + missingAField) {
            val saved = SavedStateHandle(mapOf("stack" to stored))
            assertEquals(listOf(Screen.Consoles(null)), model(saved = saved).now.stack, stored)
        }
    }

    @Test
    fun savesEveryKindOfScreen() {
        val stack =
            listOf(
                SWITCH,
                EDEN,
                Screen.Games("switch", "eden-duo", P),
                XENOBLADE,
                Screen.ConsoleGames("switch", null),
                Screen.Compare("switch", "witcher-3", null),
                Screen.Device,
                Screen.Data,
                Screen.Debug,
                Screen.Record,
            )
        val serializer = ListSerializer(Screen.serializer())
        assertEquals(stack, SAVED_JSON.decodeFromString(serializer, SAVED_JSON.encodeToString(serializer, stack)))
    }

    @Test
    fun savesAndFocusesThePlayerItOpens() {
        val settings = InMemorySettings()
        val vm = model(settings).acts(Action.SelectConsole("switch"), Action.Open(PEANUTS))
        assertEquals(listOf(SWITCH, PEANUTS), vm.now.stack)
        assertEquals("switch" to "peanuts-native", settings.lastViewed)
        assertEquals(P, vm.now.focusedDriver)
    }

    @Test
    fun focusesTheFirstUnrankedDriverWhenNoneIsRanked() {
        val vm = model().acts(Action.Open(Screen.Player("3ds", "azahar")))
        assertEquals(K, vm.now.focusedDriver)
        assertEquals(P, vm.acts(Action.FocusDriver(P)).now.focusedDriver)
    }

    @Test
    fun focusesAnotherDriverWhenARefreshDropsTheFocusedOne() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.FocusDriver(P))
        served["dataset.json"] = withoutDriver("eden-duo", P)
        assertEquals(K, vm.acts(Action.Refresh).now.focusedDriver)
    }

    @Test
    fun focusesAnotherOfTheGamesDriversWhenARefreshDropsTheFocusedOne() {
        val vm =
            model(InMemorySettings(lastViewed = "switch" to "eden-duo"))
                .acts(Action.PickGame("xenoblade-chronicles-3"), Action.FocusDriver(P))
        served["dataset.json"] = withoutDriver("eden-duo", P)
        val focused = vm.acts(Action.Refresh).now.focusedDriver
        assertEquals(listOf(SWITCH, EDEN, XENOBLADE), vm.now.stack)
        assertNotNull(focused)
        assertNotEquals(P, focused)
    }

    @Test
    fun focusesNoDriverOnTheConsolesThroughARefresh() {
        assertNull(model().acts(Action.Refresh).now.focusedDriver)
    }

    @Test
    fun keepsTheGameListsDriverFocusedThroughARefresh() {
        val vm =
            model(InMemorySettings(lastViewed = "switch" to "eden-duo"))
                .acts(Action.FocusDriver(P), Action.StartPicking, Action.Refresh)
        assertEquals(Screen.Games("switch", "eden-duo", P), vm.now.stack.last())
        assertEquals(P, vm.now.focusedDriver)
    }

    /** The sample dataset with [driver] gone from [player]'s results. */
    private fun withoutDriver(
        player: String,
        driver: String,
    ): String {
        fun JsonArray.without() = JsonArray(filter { it.jsonObject["driver"]?.jsonPrimitive?.content != driver })
        val root = Json.parseToJsonElement(fixture("sample/dataset.json")).jsonObject
        val results =
            root.getValue("results").jsonArray.map { element ->
                val result = element.jsonObject
                if (result["player"]?.jsonPrimitive?.content != player) {
                    result
                } else {
                    val games =
                        result.getValue("games").jsonArray.map {
                            val game = it.jsonObject
                            JsonObject(game + ("drivers" to game.getValue("drivers").jsonArray.without()))
                        }
                    JsonObject(
                        result +
                            mapOf(
                                "drivers" to result.getValue("drivers").jsonArray.without(),
                                "games" to JsonArray(games),
                            ),
                    )
                }
            }
        return JsonObject(root + ("results" to JsonArray(results))).toString()
    }

    @Test
    fun opensTheSamePlayerInTheOtherGroup() {
        val settings = InMemorySettings(lastViewed = "switch" to "eden-duo")
        val vm =
            model(
                settings,
            ).acts(Action.Open(XENOBLADE), Action.Open(Screen.Device), Action.ChooseGroup(GpuGroup.ADRENO_650))
        assertEquals(GpuGroup.ADRENO_650, vm.now.group)
        assertEquals(GpuGroup.ADRENO_650, settings.group)
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
        assertEquals(P, vm.now.focusedDriver)
    }

    @Test
    fun opensTheOtherGroupsConsolesWithoutACounterpart() {
        val wii = Screen.Player("wii", "dolphin")
        val vm = model().acts(Action.Open(wii), Action.Open(Screen.Device), Action.ChooseGroup(GpuGroup.ADRENO_650))
        assertEquals(listOf(Screen.Consoles(null)), vm.now.stack)
        assertNull(vm.now.focusedDriver)
    }

    @Test
    fun popsOneScreenAtATimeAndStopsAtTheLast() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.Open(XENOBLADE), Action.Back)
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
        assertEquals(K, vm.now.focusedDriver)
        assertEquals(listOf(SWITCH), vm.acts(Action.Back, Action.Back).now.stack)
    }

    @Test
    fun replacesTheConsoleOnTheConsolesScreen() {
        assertEquals(listOf(Screen.Consoles("wii")), model().acts(Action.SelectConsole("wii")).now.stack)
    }

    @Test
    fun goesStraightToTheConsoleWithX() {
        val vm =
            model(
                InMemorySettings(lastViewed = "switch" to "eden-duo"),
            ).acts(Action.Open(XENOBLADE), Action.ToConsoles)
        assertEquals(listOf(SWITCH), vm.now.stack)
    }

    @Test
    fun opensDebugInfoOverTheDataScreenAndLeavesItWithTheRail() {
        val settings = InMemorySettings(lastViewed = "switch" to "eden-duo")
        val vm = model(settings).acts(Action.RailData, Action.Open(Screen.Debug))
        assertEquals(listOf(SWITCH, EDEN, Screen.Data, Screen.Debug), vm.now.stack)
        assertEquals(listOf(SWITCH, EDEN, Screen.Data), vm.acts(Action.RailData).now.stack)
        assertEquals(listOf(SWITCH, EDEN), vm.acts(Action.Open(Screen.Debug), Action.RailResults).now.stack)
        val record = model(settings).acts(Action.RailData, Action.Open(Screen.Debug), Action.RailRecord)
        assertEquals(listOf(SWITCH, EDEN, Screen.Record), record.now.stack)
    }

    @Test
    fun opensTheDataScreenOnceAndLeavesItForTheResults() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.RailData, Action.RailData)
        assertEquals(listOf(SWITCH, EDEN, Screen.Data), vm.now.stack)
        assertEquals(listOf(SWITCH, EDEN), vm.acts(Action.RailResults).now.stack)
        assertEquals(listOf(SWITCH, EDEN), vm.acts(Action.RailResults).now.stack)
    }

    @Test
    fun stopsAtTheLastPlayer() {
        val settings = InMemorySettings(lastViewed = "switch" to "asterwake")
        val vm = model(settings).acts(Action.NextPlayer)
        assertEquals(listOf(SWITCH, CHERRY), vm.now.stack)
        assertEquals("switch" to "cherry-native", settings.lastViewed)
        assertEquals(listOf(SWITCH, CHERRY), vm.acts(Action.NextPlayer).now.stack)
        assertEquals(listOf(SWITCH, ASTERWAKE), vm.acts(Action.PreviousPlayer).now.stack)
    }

    @Test
    fun stopsAtTheFirstPlayer() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "peanuts-native")).acts(Action.PreviousPlayer)
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
        assertEquals(listOf(SWITCH, EDEN), vm.acts(Action.PreviousPlayer).now.stack)
    }

    @Test
    fun switchesToATabItsGiven() {
        val settings = InMemorySettings(lastViewed = "switch" to "eden-duo")
        val vm = model(settings).acts(Action.SwitchPlayer("peanuts-native"))
        assertEquals(listOf(SWITCH, PEANUTS), vm.now.stack)
        assertEquals("switch" to "peanuts-native", settings.lastViewed)
        assertEquals(listOf(SWITCH, PEANUTS), vm.acts(Action.SwitchPlayer("dolphin")).now.stack)
    }

    @Test
    fun knowsWhetherTheBuildCarriesTheSample() {
        assertEquals(true, model(sampleSource = SampleSource(::fixture)).now.canUseSample)
        assertEquals(false, model().now.canUseSample)
    }

    @Test
    fun stepsThroughThePlayersNumberedGames() {
        val vm =
            model(
                InMemorySettings(lastViewed = "switch" to "eden-duo"),
            ).acts(Action.Open(XENOBLADE), Action.PreviousGame)
        assertEquals(WITCHER, vm.now.stack.last())
        assertEquals(gameView(sample, eden, "witcher-3", ZoneOffset.UTC).rows.first().driver, vm.now.focusedDriver)
        assertEquals(
            XENOBLADE,
            vm
                .acts(Action.NextGame, Action.NextGame)
                .now.stack
                .last(),
        )
        val first = Screen.Game("switch", "eden-duo", "animal-crossing-new-horizons")
        assertEquals(
            first,
            vm
                .acts(Action.Back, Action.Open(first), Action.PreviousGame)
                .now.stack
                .last(),
        )
        assertEquals(listOf(SWITCH, EDEN, first), vm.now.stack)
    }

    @Test
    fun opensATouchedGameOverThePlayerInPlaceOfAGameAndOverTheGameList() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo"))
        assertEquals(listOf(SWITCH, EDEN, WITCHER), vm.acts(Action.PickGame("witcher-3")).now.stack)
        assertEquals(listOf(SWITCH, EDEN, XENOBLADE), vm.acts(Action.PickGame("xenoblade-chronicles-3")).now.stack)
        assertEquals(listOf(SWITCH, EDEN, XENOBLADE), vm.acts(Action.PickGame("not-a-game")).now.stack)
        val list = Screen.Games("switch", "eden-duo", "stock")
        assertEquals(
            listOf(SWITCH, EDEN, list, WITCHER),
            vm.acts(Action.Back, Action.Open(list), Action.PickGame("witcher-3")).now.stack,
        )
    }

    @Test
    fun picksOnTheTopScreenWithoutABottomScreen() {
        val vm =
            model(
                InMemorySettings(lastViewed = "switch" to "eden-duo"),
            ).acts(Action.FocusDriver(P), Action.StartPicking)
        assertEquals(Screen.Games("switch", "eden-duo", P), vm.now.stack.last())
        assertNull(vm.now.picking)
    }

    @Test
    fun picksOnTheBottomScreen() {
        val vm =
            model(
                InMemorySettings(lastViewed = "switch" to "eden-duo"),
            ).acts(Action.BottomScreen(true), Action.StartPicking)
        assertEquals(0, vm.now.picking)
        assertEquals(0, vm.acts(Action.MovePick(-1)).now.picking)
        assertEquals(29, vm.acts(Action.MovePick(100)).now.picking)
        vm.acts(Action.MovePick(-1), Action.ChoosePick)
        assertEquals(listOf(SWITCH, EDEN, WITCHER), vm.now.stack)
        assertNull(vm.now.picking)
    }

    @Test
    fun ignoresPickKeysWhenNoPickIsOpen() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.BottomScreen(true))
        val before = vm.now
        assertEquals(before, vm.acts(Action.MovePick(1), Action.ChoosePick).now)
    }

    @Test
    fun ignoresStepsThatDontApplyToTheGameOnScreen() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.StartPicking)
        val list = vm.now.stack
        assertEquals(list, vm.acts(Action.NextGame, Action.PreviousGame).now.stack)
        vm.acts(Action.Open(XENOBLADE))
        val game = vm.now.stack
        assertEquals(game, vm.acts(Action.PickGame("not-a-game"), Action.NextPlayer).now.stack)
    }

    @Test
    fun keepsTheFocusedDriverThroughARefreshThatKeepsItsScreen() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.FocusDriver(P))
        assertEquals(P, vm.acts(Action.Refresh).now.focusedDriver)
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
    }

    @Test
    fun tracksWhetherADriverHasFocus() {
        val vm = model(InMemorySettings(lastViewed = "switch" to "eden-duo")).acts(Action.FocusDriver(P))
        assertEquals(true, vm.now.driverFocused)
        vm.acts(Action.LeaveDrivers)
        assertEquals(false, vm.now.driverFocused)
        assertEquals(P, vm.now.focusedDriver)
    }

    @Test
    fun backCancelsAPick() {
        val vm =
            model(
                InMemorySettings(lastViewed = "switch" to "eden-duo"),
            ).acts(Action.BottomScreen(true), Action.StartPicking, Action.Back)
        assertNull(vm.now.picking)
        assertEquals(listOf(SWITCH, EDEN), vm.now.stack)
    }

    @Test
    fun endsAPickWhenTheBottomScreenGoes() {
        val vm =
            model(InMemorySettings(lastViewed = "switch" to "eden-duo"))
                .acts(Action.BottomScreen(true), Action.StartPicking, Action.BottomScreen(false))
        assertNull(vm.now.picking)
        assertEquals(false, vm.now.bottomScreen)
    }

    @Test
    fun ignoresPlayerActionsAwayFromAPlayer() {
        val vm =
            model().acts(
                Action.NextPlayer,
                Action.NextGame,
                Action.StartPicking,
                Action.MovePick(1),
                Action.ChoosePick,
                Action.ToConsoles,
            )
        assertEquals(listOf(Screen.Consoles(null)), vm.now.stack)
        assertNull(vm.now.picking)
    }

    @Test
    fun resumesASessionOnTheRecordScreen() {
        val model = model(settings = InMemorySettings().apply { lastViewed = "switch" to "eden-duo" })
        model.act(Action.ResumeSession)
        assertEquals(listOf(Screen.Consoles(null), Screen.Record), model.state.value.stack)
    }

    @Test
    fun opensRecordFromTheRailAndLeavesIt() {
        val model = model(settings = InMemorySettings().apply { lastViewed = "switch" to "eden-duo" })
        model.act(Action.RailRecord)
        assertEquals(listOf(SWITCH, EDEN, Screen.Record), model.state.value.stack)
        model.act(Action.RailRecord)
        assertEquals(listOf(SWITCH, EDEN, Screen.Record), model.state.value.stack)
        model.act(Action.RailData)
        model.act(Action.RailRecord)
        assertEquals(listOf(SWITCH, EDEN, Screen.Record), model.state.value.stack)
        model.act(Action.RailResults)
        assertEquals(listOf(SWITCH, EDEN), model.state.value.stack)
    }
}
