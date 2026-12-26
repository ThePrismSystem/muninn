package io.github.theprismsystem.muninn.data

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reads one of the site's fixtures, which the app's tests share with the site's. */
internal fun fixture(path: String): String =
    checkNotNull(DataFormatTest::class.java.classLoader?.getResource(path)) { "no fixture $path" }.readText()

class DataFormatTest {
    // Unknown keys stay an error here, so a field the TypeScript schema writes and the
    // Kotlin classes miss fails these tests.
    private val strict = Json { classDiscriminator = "kind" }

    @Test
    fun parsesTheSampleDatasetStrictly() {
        val dataset = strict.decodeFromString(Dataset.serializer(), fixture("sample/dataset.json"))
        assertEquals(9, dataset.results.size)
        val first = dataset.results.first()
        assertEquals(GpuGroup.ADRENO_740, first.gpuGroup)
        assertEquals("switch", first.console)
        assertEquals("eden-duo", first.player)
        assertEquals(Recommendation.UseDriver("k11mch1@v26.1.0"), first.recommendation)
        assertEquals(3, dataset.config.minDevices)
        // An entry with a key the classes miss reads as no top run, so its presence is checked too.
        val withoutTopRun = dataset.results.filter { result -> result.games.any { it.topRun == null } }
        assertEquals(listOf("azahar"), withoutTopRun.map { it.player })
    }

    @Test
    fun readsACatalogGameThatStillCarriesNativePort() {
        val title = "\"title\": \"Tears of the Kingdom\""
        val older = fixture("sample/catalog.json").replaceFirst(title, "$title, \"nativePort\": false")
        assertTrue("\"nativePort\"" in older)
        val games = DataFormat.parseCatalog(older).games
        assertEquals(CatalogGame("tears-of-the-kingdom", "Tears of the Kingdom", "switch"), games.first())
    }

    @Test
    fun parsesTheSampleCatalogStrictly() {
        val catalog = strict.decodeFromString(Catalog.serializer(), fixture("sample/catalog.json"))
        assertEquals(4, catalog.consoles.size)
        assertEquals(6, catalog.players.size)
        assertEquals(4, catalog.thorModels.size)
        assertEquals(36, catalog.games.size)
        assertEquals(
            "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
            catalog.releases
                .getValue("k11mch1")
                .first()
                .url,
        )
    }

    @Test
    fun theSampleCatalogListsPackages() {
        val catalog = strict.decodeFromString(Catalog.serializer(), fixture("sample/catalog.json"))
        val release = catalog.releases.getValue("k11mch1").first()
        assertEquals("Turnip_v26.1.0_R1.zip", release.packages.first().name)
        assertEquals(
            64,
            release.packages
                .first()
                .sha256
                ?.length,
        )
    }

    @Test
    fun findsAResultByGroupConsoleAndPlayer() {
        val data =
            ResultsData(
                DataFormat.parseDataset(fixture("sample/dataset.json")),
                DataFormat.parseCatalog(fixture("sample/catalog.json")),
            )
        assertEquals(Recommendation.Stock, data.result(GpuGroup.ADRENO_650, "gamecube", "dolphin")?.recommendation)
        assertEquals(null, data.result(GpuGroup.ADRENO_650, "3ds", "azahar"))
    }

    private fun topRun(
        text: String,
        player: String,
        game: String,
    ): TopRun? =
        DataFormat
            .parseDataset(text)
            .results
            .first { it.player == player }
            .games
            .single { it.game == game }
            .topRun

    @Test
    fun readsEachPlayersTopRun() {
        assertEquals(
            TopRun(
                driver = "purple-turnip@T22",
                averageFps = 37.2,
                onePercentLowFps = 30.4,
                stuttersPerMinute = 0.0,
                glitches = TopRunGlitches.NONE,
                entry = RunEntry.RECORDED,
                submittedAt = "2026-12-10T21:15:00.000Z",
                thorModel = "thor-max",
                targetFps = 60.0,
                playerVersion = "1.0.13",
                performanceMode = "High performance",
                fanSetting = "Custom",
                fanSpeedPercent = 80,
                tuning = Tuning("Medium Underclock", listOf(1_785_600, 2_803_200, 2_592_000), 550_000_000),
            ),
            topRun(fixture("sample/dataset.json"), "asterwake", "tears-of-the-kingdom"),
        )
        assertNull(topRun(fixture("sample/dataset.json"), "azahar", "pokemon-x"))
    }

    @Test
    fun readsADatasetFromBeforeTopRuns() {
        val topRuns = Regex(",\\s*\"topRun\": (null|\\{(?:[^{}]|\\{[^{}]*\\})*\\})")
        val older = fixture("sample/dataset.json").replace(topRuns, "")
        assertTrue("topRun" !in older)
        assertEquals(9, DataFormat.parseDataset(older).results.size)
        assertNull(topRun(older, "asterwake", "tears-of-the-kingdom"))
    }

    @Test
    fun keepsAPlayerWhoseTopRunHasAFanSettingAddedLater() {
        val newer = fixture("sample/dataset.json").replace("\"fanSetting\": \"Sport\"", "\"fanSetting\": \"Turbo\"")
        assertEquals("Turbo", topRun(newer, "eden-duo", "tears-of-the-kingdom")?.fanSetting)
    }

    @Test
    fun leavesOutATopRunWhoseGlitchesOrEntryWereAddedLater() {
        val sample = fixture("sample/dataset.json")
        val tears = Regex(""""game": "tears-of-the-kingdom"""")
        for ((field, value) in listOf("glitches" to "flicker", "entry" to "imported")) {
            val newer = sample.replace(Regex(""""$field": "(none|minor|recorded|typed)""""), "\"$field\": \"$value\"")
            assertTrue(tears.containsMatchIn(newer))
            assertNull(topRun(newer, "asterwake", "tears-of-the-kingdom"), field)
            assertEquals(9, DataFormat.parseDataset(newer).results.size)
        }
    }

    @Test
    fun leavesOutATopRunWhoseTimeItCantRead() {
        val sample = fixture("sample/dataset.json").replace("2026-12-10T21:15:00.000Z", "last night")
        assertNull(topRun(sample, "asterwake", "tears-of-the-kingdom"))
    }

    @Test
    fun parsesTheEmptyDataset() {
        val dataset = strict.decodeFromString(Dataset.serializer(), fixture("empty/dataset.json"))
        assertTrue(dataset.results.isEmpty())
        strict.decodeFromString(Catalog.serializer(), fixture("empty/catalog.json"))
    }

    @Test
    fun ignoresFieldsItDoesNotKnow() {
        val sample = fixture("sample/dataset.json")
        val firstDriver = Regex(""""drivers":\s*\[\s*\{""").find(sample)!!.range.last + 1
        val extended =
            "{\"extra\": 1, " +
                sample.substring(sample.indexOf('{') + 1, firstDriver) +
                "\"newField\": true, " +
                sample.substring(firstDriver)
        val dataset = DataFormat.parseDataset(extended)
        assertEquals(9, dataset.results.size)
    }

    @Test
    fun leavesOutResultsItCantRead() {
        val sample = fixture("sample/dataset.json")
        val newGroup = sample.replaceFirst("\"gpuGroup\": \"adreno-650\"", "\"gpuGroup\": \"adreno-830\"")
        assertEquals(8, DataFormat.parseDataset(newGroup).results.size)
        val newKind = sample.replaceFirst("\"kind\": \"none\"", "\"kind\": \"two-drivers\"")
        assertEquals(8, DataFormat.parseDataset(newKind).results.size)
    }

    @Test
    fun refusesAResultWithAFieldMissingOrOfTheWrongType() {
        val sample = fixture("sample/dataset.json")
        val missing = sample.replaceFirst("\"recommendation\":", "\"renamedRecommendation\":")
        assertFailsWith<BadDataException> { DataFormat.parseDataset(missing) }
        val wrongType = sample.replaceFirst("\"drivers\": [", "\"drivers\": \"none\", \"oldDrivers\": [")
        assertFailsWith<BadDataException> { DataFormat.parseDataset(wrongType) }
    }

    @Test
    fun readsAPlayerOfANewKindWithoutItsKind() {
        val catalog = fixture("sample/catalog.json").replaceFirst("\"kind\": \"native-port\"", "\"kind\": \"recomp\"")
        val players = DataFormat.parseCatalog(catalog).players
        assertEquals(6, players.size)
        assertNull(players.single { it.id == "peanuts-native" }.kind)
    }

    @Test
    fun leavesOutAThorModelOfAGroupItDoesntKnow() {
        val catalog =
            fixture(
                "sample/catalog.json",
            ).replace("\"gpuGroup\": \"adreno-650\"", "\"gpuGroup\": \"adreno-830\"")
        assertEquals(3, DataFormat.parseCatalog(catalog).thorModels.size)
    }

    @Test
    fun refusesATimestampItCantRead() {
        val sample =
            fixture(
                "sample/dataset.json",
            ).replace("\"generatedAt\": \"2026-12-11T03:00:00.000Z\"", "\"generatedAt\": \"last night\"")
        assertFailsWith<BadDataException> { DataFormat.parseDataset(sample) }
    }

    @Test
    fun refusesANewerFormat() {
        val newer = """{"formatVersion": 2, "results": "a shape this app has never seen"}"""
        val error = assertFailsWith<NewerFormatException> { DataFormat.parseDataset(newer) }
        assertEquals(2, error.version)
    }

    @Test
    fun refusesDataCutOffMidway() {
        val sample = fixture("sample/dataset.json")
        assertFailsWith<BadDataException> { DataFormat.parseDataset(sample.substring(0, sample.length / 2)) }
        assertFailsWith<BadDataException> {
            DataFormat.parseCatalog(fixture("sample/catalog.json").let { it.substring(0, it.length / 2) })
        }
    }
}
