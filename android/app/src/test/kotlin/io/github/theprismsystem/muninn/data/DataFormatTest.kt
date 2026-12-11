package io.github.theprismsystem.muninn.data

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        assertEquals(7, dataset.results.size)
        val first = dataset.results.first()
        assertEquals(GpuGroup.ADRENO_740, first.gpuGroup)
        assertEquals("switch", first.console)
        assertEquals("eden-duo", first.player)
        assertEquals(Recommendation.UseDriver("k11mch1@v26.1.0"), first.recommendation)
        assertEquals(3, dataset.config.minDevices)
    }

    @Test
    fun parsesTheSampleCatalogStrictly() {
        val catalog = strict.decodeFromString(Catalog.serializer(), fixture("sample/catalog.json"))
        assertEquals(4, catalog.consoles.size)
        assertEquals(4, catalog.players.size)
        assertEquals(37, catalog.games.size)
        assertEquals(
            "https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v26.1.0",
            catalog.releases
                .getValue("k11mch1")
                .first()
                .url,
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
        assertEquals(7, dataset.results.size)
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
