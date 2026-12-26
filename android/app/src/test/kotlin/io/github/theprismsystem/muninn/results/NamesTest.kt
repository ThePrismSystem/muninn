package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.CatalogGame
import io.github.theprismsystem.muninn.data.DataFormat
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.data.fixture
import org.junit.Test
import kotlin.test.assertEquals

// Ported from site/src/lib/names.test.ts.
class NamesTest {
    private val catalog = DataFormat.parseCatalog(fixture("sample/catalog.json"))

    @Test
    fun namesStockPlainly() {
        assertEquals(DriverName("Stock", "Stock", null, null), catalog.driverName("stock"))
    }

    @Test
    fun namesAReleaseByItsSourceAndLinksTheRelease() {
        assertEquals(
            DriverName(
                label = "K11MCH1 AdrenoTools drivers v26.1.0",
                short = "K11MCH1 AdrenoTools drivers",
                releaseUrl = "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
                repository = "K11MCH1/AdrenoToolsDrivers",
            ),
            catalog.driverName("k11mch1@v26.1.0"),
        )
    }

    @Test
    fun linksTheReleasesPageWhenTheCatalogDoesntListTheRelease() {
        assertEquals(
            "https://github.com/Weab-chan/freedreno_turnip-CI/releases",
            catalog.driverName("weab-chan-turnip-ci@r5").releaseUrl,
        )
    }

    @Test
    fun namesADriverIdWithNoReleaseByItsSourceAlone() {
        assertEquals(
            DriverName(
                label = "K11MCH1 AdrenoTools drivers",
                short = "K11MCH1 AdrenoTools drivers",
                releaseUrl = "https://github.com/K11MCH1/AdrenoToolsDrivers/releases",
                repository = "K11MCH1/AdrenoToolsDrivers",
            ),
            catalog.driverName("k11mch1"),
        )
    }

    @Test
    fun fallsBackToTheIdForASourceTheCatalogLacks() {
        assertEquals(DriverName("ghost@1", "ghost", null, null), catalog.driverName("ghost@1"))
    }

    @Test
    fun usesTheCatalogsNameOrTheIdWhenItsMissing() {
        assertEquals("GameCube", catalog.consoleName("gamecube"))
        assertEquals("n64", catalog.consoleName("n64"))
        assertEquals(PlayerName("Peanuts Native", PlayerKind.NATIVE_PORT), catalog.playerOf("peanuts-native"))
        assertEquals(PlayerName("mupen", null), catalog.playerOf("mupen"))
        assertEquals("Mario Galaxy", catalog.gameTitle("wii", "mario-galaxy"))
        assertEquals("mystery", catalog.gameTitle("wii", "mystery"))
    }

    @Test
    fun splitsACustomIdAtItsFirstAtAndReadsStockAndABareSourceId() {
        assertEquals(null, driverIdParts("stock"))
        assertEquals(DriverIdParts("purple-turnip", "v25.1.0"), driverIdParts("purple-turnip@v25.1.0"))
        assertEquals(DriverIdParts("k11mch1", "v1@rc"), driverIdParts("k11mch1@v1@rc"))
        assertEquals(DriverIdParts("k11mch1", ""), driverIdParts("k11mch1"))
    }

    @Test
    fun ordersTitlesByTheirLettersIgnoringAccentsAndCaseThenAsWritten() {
        val titles =
            listOf("Zelda", "Café Rush", "Metroid Prime: Remastered", "cafe rush", "Animal Crossing", "Metroid Prime 2")
        assertEquals(
            listOf(
                "Animal Crossing",
                "Café Rush",
                "cafe rush",
                "Metroid Prime 2",
                "Metroid Prime: Remastered",
                "Zelda",
            ),
            titles.sortedWith(TITLE_ORDER),
        )
    }

    @Test
    fun takesAGamesTitleFromItsOwnConsoleSinceIdsAreUniqueOnlyPerConsole() {
        val shared =
            catalog.copy(
                games =
                    listOf(
                        CatalogGame("sonic", "Sonic the Hedgehog (Genesis)", "genesis"),
                        CatalogGame("sonic", "Sonic the Hedgehog (Master System)", "sms"),
                    ),
            )
        assertEquals("Sonic the Hedgehog (Genesis)", shared.gameTitle("genesis", "sonic"))
        assertEquals("Sonic the Hedgehog (Master System)", shared.gameTitle("sms", "sonic"))
        assertEquals("sonic", shared.gameTitle("gamecube", "sonic"))
    }

    @Test
    fun namesEachGpuGroupByItsThorModelsAndGpu() {
        assertEquals("Thor Base, Pro, Max", catalog.groupLabel(GpuGroup.ADRENO_740))
        assertEquals("Thor Lite", catalog.groupLabel(GpuGroup.ADRENO_650))
        assertEquals("Adreno 740", catalog.gpuName(GpuGroup.ADRENO_740))
        val renamed = catalog.copy(thorModels = catalog.thorModels.map { it.copy(name = it.name.replace("Thor ", "")) })
        assertEquals("Base, Pro, Max", renamed.groupLabel(GpuGroup.ADRENO_740))
        val bare = catalog.copy(thorModels = emptyList())
        assertEquals("adreno-650", bare.groupLabel(GpuGroup.ADRENO_650))
        assertEquals("adreno-650", bare.gpuName(GpuGroup.ADRENO_650))
    }

    @Test
    fun namesAGpuFamily() {
        assertEquals("Adreno 6xx", familyName("adreno-6xx"))
        assertEquals("Adreno 7xx", familyName("adreno-7xx"))
        assertEquals("Adreno 8xx", familyName("adreno-8xx"))
    }
}
