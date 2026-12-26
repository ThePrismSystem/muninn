package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.DataFormat
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.Recommendation
import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.data.fixture
import org.junit.Test
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Ported from site/src/lib/view.test.ts with the same fixture and the same expected values,
// so the app and the site show the same views. Cases about hrefs, link previews and group
// links stay with the site; the app navigates by ids.

internal val sample =
    ResultsData(
        DataFormat.parseDataset(fixture("sample/dataset.json")),
        DataFormat.parseCatalog(fixture("sample/catalog.json")),
    )
internal const val K = "k11mch1@v26.1.0"
internal const val P = "purple-turnip@T22"
internal const val W = "weab-chan-turnip-ci@r5"
internal val UTC: ZoneOffset = ZoneOffset.UTC

internal fun result(
    group: GpuGroup,
    console: String,
    player: String,
): PlayerResult = checkNotNull(sample.result(group, console, player)) { "no $group $console $player in the sample" }

internal val eden = result(GpuGroup.ADRENO_740, "switch", "eden-duo")
private val peanuts = result(GpuGroup.ADRENO_740, "switch", "peanuts-native")
private val azahar = result(GpuGroup.ADRENO_740, "3ds", "azahar")

private fun withResults(vararg results: PlayerResult) =
    sample.copy(dataset = sample.dataset.copy(results = results.toList()))

private fun renamed(
    result: PlayerResult,
    from: String,
    to: String,
): PlayerResult =
    result.copy(
        recommendation =
            if (result.recommendation ==
                Recommendation.UseDriver(from)
            ) {
                Recommendation.UseDriver(to)
            } else {
                result.recommendation
            },
        drivers = result.drivers.map { if (it.driver == from) it.copy(driver = to) else it },
        games =
            result.games.map { game ->
                game.copy(drivers = game.drivers.map { if (it.driver == from) it.copy(driver = to) else it })
            },
    )

class HomeViewTest {
    @Test
    fun listsConsolesAndPlayersInCatalogOrderWithTheirLine() {
        val sections = homeView(sample, GpuGroup.ADRENO_740)
        assertEquals(listOf("switch", "3ds", "gamecube", "wii"), sections.map { it.console })
        assertEquals(
            listOf(
                PlayerRow(
                    player = "eden-duo",
                    name = "Eden Duo",
                    kind = PlayerKind.EMULATOR,
                    line = "Use K11MCH1 AdrenoTools drivers v26.1.0 · 6\u00A0devices",
                    delta = Delta("+14.2%", Trend.AHEAD),
                    best = true,
                ),
                PlayerRow(
                    player = "peanuts-native",
                    name = "Peanuts Native",
                    kind = PlayerKind.NATIVE_PORT,
                    line = "Stock is fine here · 4\u00A0devices",
                    delta = Delta("0.0%", Trend.EVEN),
                    best = false,
                ),
                PlayerRow(
                    player = "asterwake",
                    name = "Asterwake",
                    kind = PlayerKind.NATIVE_PORT,
                    line = "Use Mr. Purple Turnip T22 · 4\u00A0devices",
                    delta = Delta("+16.0%", Trend.AHEAD),
                    best = true,
                ),
                PlayerRow(
                    player = "cherry-native",
                    name = "Cherry Native",
                    kind = PlayerKind.NATIVE_PORT,
                    line = "Needs 3\u00A0devices · 1 so far",
                    delta = null,
                    best = false,
                ),
            ),
            sections.first().players,
        )
    }

    @Test
    fun summarizesEachConsoleByItsPlayers() {
        val sections = homeView(sample, GpuGroup.ADRENO_740)
        assertEquals(listOf("4\u00A0players", "Azahar", "Dolphin", "Dolphin"), sections.map { it.summary })
    }

    @Test
    fun namesTheGroupsGpuAndModels() {
        assertEquals("Adreno 740 · Thor Base, Pro, Max", groupLine(sample.catalog, GpuGroup.ADRENO_740))
        assertEquals("Adreno 650 · Thor Lite", groupLine(sample.catalog, GpuGroup.ADRENO_650))
    }

    @Test
    fun countsOnlyDriversBuiltForThisGpuAndSaysNotRankedYetOnceEnoughDevicesAreIn() {
        fun line(
            forThisGpu: Boolean = true,
            devices: Int = 2,
        ): String {
            val changed =
                azahar.copy(
                    drivers =
                        azahar.drivers.map {
                            if (it.isStock) {
                                it
                            } else {
                                it.copy(
                                    forThisGpu = forThisGpu,
                                    devices = devices,
                                )
                            }
                        },
                    games =
                        azahar.games.map { game ->
                            game.copy(
                                drivers =
                                    game.drivers.map {
                                        if (it.isStock) it else it.copy(forThisGpu = forThisGpu, devices = devices)
                                    },
                            )
                        },
                )
            return homeView(withResults(changed), GpuGroup.ADRENO_740)
                .single()
                .players
                .single()
                .line
        }
        assertEquals("Needs 3\u00A0devices · 0 so far", line(forThisGpu = false))
        assertEquals("Not ranked yet · 3\u00A0devices", line(devices = 3))
    }

    @Test
    fun saysHowManyDevicesAPlayerStillNeedsCountingCustomDrivers() {
        val row = homeView(sample, GpuGroup.ADRENO_740).single { it.console == "3ds" }.players.single()
        assertEquals("Needs 3\u00A0devices · 2 so far", row.line)
        assertNull(row.delta)
        assertEquals(false, row.best)
    }

    @Test
    fun marksAMaintainerTestedRecommendation() {
        val tested = withResults(peanuts.copy(recommendation = Recommendation.UseDriver(P)))
        assertEquals(
            "Use Mr. Purple Turnip T22 · 3\u00A0devices · maintainer-tested",
            homeView(tested, GpuGroup.ADRENO_740)
                .single()
                .players
                .single()
                .line,
        )
    }

    @Test
    fun showsTheIdOfAConsoleOrPlayerTheCatalogNoLongerHas() {
        val section =
            homeView(
                withResults(peanuts.copy(console = "n64", player = "mupen")),
                GpuGroup.ADRENO_740,
            ).single()
        assertEquals("n64", section.name)
        assertEquals("mupen", section.players.single().name)
        assertNull(section.players.single().kind)
    }

    @Test
    fun isEmptyForAnEmptyDataset() {
        assertEquals(emptyList(), homeView(withResults(), GpuGroup.ADRENO_740))
    }

    @Test
    fun listsConsolesTheCatalogLacksAfterTheKnownOnesInTheOrderTheyCame() {
        val strays =
            withResults(
                peanuts.copy(console = "n64", player = "mupen"),
                peanuts.copy(console = "arcade", player = "cabinet"),
                peanuts,
            )
        assertEquals(listOf("switch", "n64", "arcade"), homeView(strays, GpuGroup.ADRENO_740).map { it.console })
    }
}

class PlayerViewTest {
    private val view = playerView(sample, eden, UTC)

    @Test
    fun readsOutTheRecommendationAndWhatBacksIt() {
        assertEquals(
            Readout(
                title = "Use K11MCH1 AdrenoTools drivers v26.1.0",
                delta = Delta("+14.2%", Trend.AHEAD),
                best = true,
                sentence = "Faster than stock in all 30\u00A0games, backed by 6\u00A0devices.",
                source =
                    Source(
                        repository = "K11MCH1/AdrenoToolsDrivers",
                        url = "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
                    ),
                runnerUp =
                    RunnerUp(
                        label = "Mr. Purple Turnip T22",
                        delta = Delta("+15.2%", Trend.AHEAD),
                        flag = "Crashes or breaks 1\u00A0game",
                    ),
            ),
            view.readout,
        )
    }

    @Test
    fun leadsTheSplitsWithTheRecommendationEvenPastAFasterFlaggedDriver() {
        assertEquals(listOf(K, P, "stock", W), view.splits.map { it.driver })
        assertEquals(listOf(true, false, false, false), view.splits.map { it.best })
        val (purple, stock, weab) = view.splits.drop(1)
        assertEquals("Crashes or breaks 1\u00A0game", purple.flag)
        assertTrue(purple.maintainerTested)
        assertTrue(stock.stock)
        assertEquals(Delta("0.0%", Trend.EVEN), stock.delta)
        assertTrue(weab.unverified)
        assertEquals(Delta("−1.8%", Trend.BEHIND), weab.delta)
        assertEquals("https://github.com/Weab-chan/freedreno_turnip-CI/releases", weab.releaseUrl)
    }

    @Test
    fun listsDriversThatArentRankedWithTheirCaption() {
        assertEquals(
            listOf(
                UnrankedRow(
                    "whitebelyash-turnip-ci@v1",
                    "whitebelyash Turnip CI v1",
                    "built for Adreno 8xx, not ranked here",
                    null,
                    null,
                ),
                UnrankedRow(
                    "purple-turnip@T21",
                    "Mr. Purple Turnip T21",
                    "needs 1\u00A0more device",
                    Delta("+5.0%", Trend.AHEAD),
                    null,
                ),
            ),
            view.unranked,
        )
    }

    @Test
    fun keepsTheFlagOfADriverThatIsntRankedButBreaksGames() {
        val t21 = "purple-turnip@T21"
        val flagged =
            eden.copy(
                drivers = eden.drivers.map { if (it.driver == t21) it.copy(flaggedGames = listOf("hades")) else it },
                games =
                    eden.games.map { game ->
                        game.copy(
                            drivers =
                                game.drivers.map {
                                    if (it.driver == t21 && game.game == "hades") it.copy(flagged = true) else it
                                },
                        )
                    },
            )
        val only = withResults(flagged)

        fun flag(rows: List<UnrankedRow>) = rows.single { it.driver == t21 }.flag
        assertEquals("Crashes or breaks 1\u00A0game", flag(playerView(only, flagged, UTC).unranked))
        assertEquals("Crashes or breaks this game", flag(gameView(only, flagged, "hades", UTC).unranked))
    }

    @Test
    fun saysADifferentGpuWhenTheSourceIsUnknown() {
        val ghost = renamed(eden, "whitebelyash-turnip-ci@v1", "ghost@1")
        assertEquals(
            "built for a different GPU, not ranked here",
            playerView(sample, ghost, UTC).unranked.single { it.driver == "ghost@1" }.caption,
        )
    }

    @Test
    fun numbersGamesByTitleAndMarksEachGamesBestDriver() {
        assertEquals(listOf(K, P, W), view.columns.map { it.driver })
        assertEquals((1..30).toList(), view.games.map { it.number })
        val tears = view.games.single { it.game == "tears-of-the-kingdom" }
        assertTrue(tears.cells.single { it.driver == P }.flagged)
        assertEquals("K11MCH1 AdrenoTools drivers", tears.best)
        assertTrue(tears.cells.single { it.driver == K }.best)
    }

    @Test
    fun sortsTitlesTheWayPeopleReadThem() {
        val okami =
            sample.copy(
                catalog =
                    sample.catalog.copy(
                        games =
                            sample.catalog.games.map {
                                if (it.id ==
                                    "tears-of-the-kingdom"
                                ) {
                                    it.copy(title = "Ōkami")
                                } else {
                                    it
                                }
                            },
                    ),
            )
        val titles = playerView(okami, eden, UTC).games.map { it.title }
        assertNotEquals("Ōkami", titles.last())
        assertTrue(titles.indexOf("Ōkami") < titles.indexOfFirst { it.startsWith("Super Mario") })
    }

    @Test
    fun showsNothingForADriverWithNoResultInAGame() {
        val remastered = view.games.single { it.game == "metroid-prime-remastered" }
        assertNull(remastered.cells.single { it.driver == W }.delta)
    }

    @Test
    fun drawsAGraphPerColumnAndSelectsTheRecommendation() {
        assertEquals(listOf(K, P, W), view.graphs.map { it.driver })
        assertEquals(
            30,
            view.graphs
                .first()
                .points.size,
        )
        assertEquals(K, view.selected)
        val tears = view.games.single { it.game == "tears-of-the-kingdom" }.number
        assertNull(
            view.graphs[1]
                .points
                .single { it.number == tears }
                .percent,
        )
    }

    @Test
    fun givesTabsTheDeviceCountTheUpdateTimeAndTheMetaLine() {
        assertEquals(
            listOf(
                Tab("eden-duo", "Eden Duo", PlayerKind.EMULATOR, current = true),
                Tab("peanuts-native", "Peanuts Native", PlayerKind.NATIVE_PORT, current = false),
                Tab("asterwake", "Asterwake", PlayerKind.NATIVE_PORT, current = false),
                Tab("cherry-native", "Cherry Native", PlayerKind.NATIVE_PORT, current = false),
            ),
            view.tabs,
        )
        assertEquals(7, view.devices)
        assertEquals("updated 11 Dec 2026, 03:00", view.updated)
        assertEquals("Splits against stock · Vulkan · 7\u00A0devices · updated 11 Dec 2026, 03:00", view.meta)
        assertEquals("Switch", view.consoleName)
        assertEquals("Adreno 740", view.gpu)
        assertEquals("Thor Base, Pro, Max", view.groupLabel)
        assertEquals("Eden Duo", view.name)
        assertEquals(PlayerKind.EMULATOR, view.kind)
    }

    @Test
    fun saysStockIsFineWhenNoDriverBeatsItByTheMargin() {
        val stockView = playerView(sample, peanuts, UTC)
        assertEquals("Stock is fine here", stockView.readout.title)
        assertEquals(false, stockView.readout.best)
        assertEquals("No driver beats stock by 3% or more yet.", stockView.readout.sentence)
        assertEquals(RunnerUp("Mr. Purple Turnip T22", Delta("+1.0%", Trend.AHEAD), null), stockView.readout.runnerUp)
        assertEquals("Stock", stockView.games.first().best)
    }

    @Test
    fun saysWhatAnUnrankedPlayerNeedsWithNoTableOrGraph() {
        val none = playerView(sample, azahar, UTC)
        assertEquals(
            Readout(
                title = "Not ranked yet",
                delta = null,
                best = false,
                sentence = "Each driver needs 3\u00A0devices before it's ranked.",
                source = null,
                runnerUp = null,
            ),
            none.readout,
        )
        assertEquals(emptyList(), none.columns)
        assertEquals(emptyList(), none.graphs)
        assertNull(none.selected)
        assertEquals("Not ranked yet", none.games.first().best)
        assertEquals(listOf("needs 1\u00A0more device"), none.unranked.map { it.caption })
    }

    @Test
    fun countsDevicesWithinOneGameSinceADriverIsRankedGameByGame() {
        val game = azahar.games.first()
        val sparse =
            azahar.copy(
                drivers =
                    azahar.drivers.map {
                        it.copy(devices = 4)
                    },
                games = listOf(game, game.copy(game = "pokemon-y")),
            )
        val only = withResults(sparse)
        assertEquals(
            "Needs 3\u00A0devices · 2 so far",
            homeView(only, GpuGroup.ADRENO_740)
                .single()
                .players
                .single()
                .line,
        )
        assertEquals(listOf("needs 1\u00A0more device"), playerView(only, sparse, UTC).unranked.map { it.caption })
    }

    @Test
    fun saysHowManyGamesTheRecommendedDriverWinsWhenItDoesntWinThemAll() {
        val first = eden.games.first()
        val lost =
            eden.copy(
                games =
                    listOf(
                        first.copy(
                            drivers =
                                first.drivers.map {
                                    if (it.driver ==
                                        K
                                    ) {
                                        it.copy(percent = -0.02)
                                    } else {
                                        it
                                    }
                                },
                        ),
                    ) +
                        eden.games.drop(1),
            )
        assertEquals(
            "Faster than stock in 29 of 30\u00A0games, backed by 6\u00A0devices.",
            playerView(sample, lost, UTC).readout.sentence,
        )
    }

    @Test
    fun givesNoSourceLinkForARecommendedDriverTheCatalogDoesntKnow() {
        val ghost = renamed(eden, K, "ghost@1")
        assertEquals("Use ghost@1", playerView(sample, ghost, UTC).readout.title)
        assertNull(playerView(sample, ghost, UTC).readout.source)
        assertEquals("Use ghost@1", gameView(sample, ghost, "hades", UTC).readout.title)
        assertNull(gameView(sample, ghost, "hades", UTC).readout.source)
    }

    @Test
    fun treatsARankedDriverWithNoLeadOverStockAsNotRanked() {
        val unlinked = eden.copy(drivers = eden.drivers.map { if (it.driver == W) it.copy(percent = null) else it })
        val view = playerView(sample, unlinked, UTC)
        assertTrue(W !in view.splits.map { it.driver })
        assertEquals("not ranked yet", view.unranked.single { it.driver == W }.caption)
    }

    @Test
    fun namesAGamesBestDriverEvenWhenItIsntOneOfThePlayersColumns() {
        val unlinked =
            eden.copy(
                recommendation = Recommendation.Stock,
                drivers = eden.drivers.map { if (it.driver == K) it.copy(percent = null) else it },
            )
        val view = playerView(sample, unlinked, UTC)
        assertTrue(K !in view.columns.map { it.driver })
        assertEquals("K11MCH1 AdrenoTools drivers", view.games.single { it.game == "hades" }.best)
    }

    @Test
    fun failsLoudlyWhenARecommendationNamesADriverItsResultDoesntList() {
        val broken = eden.copy(drivers = eden.drivers.filter { it.driver != K })
        val error = assertFailsWith<IllegalStateException> { playerView(sample, broken, UTC) }
        assertEquals("eden-duo on adreno-740 recommends $K, which isn't among its ranked drivers", error.message)
    }

    @Test
    fun saysItsOneGameWhenADriverHasOnlyOne() {
        val dolphin = playerView(sample, result(GpuGroup.ADRENO_740, "wii", "dolphin"), UTC)
        assertEquals("Faster than stock in its one game, backed by 3\u00A0devices.", dolphin.readout.sentence)
    }

    @Test
    fun usesFullLabelsWhenTwoColumnsShareASource() {
        val twins =
            eden.copy(
                drivers =
                    eden.drivers.map {
                        if (it.driver ==
                            W
                        ) {
                            it.copy(driver = "purple-turnip@T20")
                        } else {
                            it
                        }
                    },
            )
        assertEquals(
            listOf("K11MCH1 AdrenoTools drivers", "Mr. Purple Turnip T22", "Mr. Purple Turnip T20"),
            playerView(sample, twins, UTC).columns.map { it.short },
        )
    }
}

class GameViewTest {
    @Test
    fun ranksOneGamesDriversWithTheirFrameRates() {
        val view = gameView(sample, eden, "xenoblade-chronicles-3", UTC)
        assertEquals("Xenoblade Chronicles 3", view.title)
        assertEquals("Use Mr. Purple Turnip T22", view.readout.title)
        assertEquals(P, view.rows.first().driver)
        assertTrue(view.rows.first().best)
        val weab = view.rows.single { it.driver == W }
        assertEquals(
            listOf("n/a", "n/a", "n/a"),
            listOf(weab.averageFps, weab.onePercentLowFps, weab.stuttersPerMinute),
        )
        assertEquals("30.0", view.rows.single { it.stock }.averageFps)
        assertTrue(weab.unverified)
        assertEquals(false, weab.maintainerTested)
    }

    @Test
    fun namesWhereTheGameSitsAndHowManyDevicesBackIt() {
        val view = gameView(sample, eden, "xenoblade-chronicles-3", UTC)
        assertEquals("Switch · Eden Duo · Adreno 740", view.breadcrumb)
        assertEquals("Splits against stock in this game · Vulkan · updated 11 Dec 2026, 03:00", view.meta)
        assertEquals("updated 11 Dec 2026, 03:00", view.updated)
    }

    @Test
    fun marksAMaintainerTestedDriverInOneGame() {
        val tested =
            eden.copy(
                games =
                    eden.games.map { game ->
                        game.copy(
                            drivers =
                                game.drivers.map {
                                    if (it.driver ==
                                        P
                                    ) {
                                        it.copy(maintainerTested = true)
                                    } else {
                                        it
                                    }
                                },
                        )
                    },
            )
        val row = gameView(sample, tested, "xenoblade-chronicles-3", UTC).rows.single { it.driver == P }
        assertTrue(row.maintainerTested)
        assertEquals(false, row.unverified)
    }

    @Test
    fun notesMinorGlitchesWithoutFlaggingThem() {
        val row = gameView(sample, eden, "super-mario-odyssey", UTC).rows.single { it.driver == P }
        assertEquals(false, row.flagged)
        assertEquals("minor glitches on 1\u00A0device", row.minorGlitches)
    }

    @Test
    fun flagsANextBestDriverThatBreaksTheGame() {
        assertEquals(
            RunnerUp("Mr. Purple Turnip T22", Delta("+5.0%", Trend.AHEAD), "Crashes or breaks this game"),
            gameView(sample, eden, "tears-of-the-kingdom", UTC).readout.runnerUp,
        )
        assertNull(gameView(sample, eden, "xenoblade-chronicles-3", UTC).readout.runnerUp?.flag)
    }

    @Test
    fun saysStockIsFineInAGameNoDriverBeatsByTheMargin() {
        val readout = gameView(sample, peanuts, "super-mario-odyssey", UTC).readout
        assertEquals("Stock is fine here", readout.title)
        assertEquals(false, readout.best)
        assertEquals("No driver beats stock by 3% or more in this game yet.", readout.sentence)
    }

    @Test
    fun saysNotRankedYetForAGameTheResultDoesntHave() {
        val view = gameView(sample, eden, "missing-game", UTC)
        assertEquals("Not ranked yet", view.readout.title)
        assertEquals(emptyList(), view.rows)
        assertEquals("Splits against stock in this game · Vulkan · updated 11 Dec 2026, 03:00", view.meta)
    }

    @Test
    fun saysNotRankedYetForAGameNoDriverIsRankedIn() {
        val view = gameView(sample, azahar, "pokemon-x", UTC)
        assertEquals("Not ranked yet", view.readout.title)
        assertEquals(listOf("needs 1\u00A0more device"), view.unranked.map { it.caption })
    }
}
