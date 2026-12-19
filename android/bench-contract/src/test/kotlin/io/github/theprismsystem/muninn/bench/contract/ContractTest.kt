package io.github.theprismsystem.muninn.bench.contract

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContractTest {
    private val turnip =
        PackageRef(
            source = "k11mch1",
            release = "v26.0.0_R8",
            name = "Turnip_v26.0.0_R8.zip",
            url = "https://github.com/K11MCH1/AdrenoToolsDrivers/releases/download/v26.0.0_R8/Turnip_v26.0.0_R8.zip",
            sizeBytes = 41_943_040,
            sha256 = "ab".repeat(32),
        )

    private val stockProperties =
        DriverProperties(
            driverId = 8,
            driverVersion = (512L shl 22) or (676L shl 12) or 53,
            driverName = "Qualcomm Technologies Inc. Adreno Vulkan Driver",
            driverInfo = "Driver Build: made up",
            apiVersion = (1L shl 22) or (3L shl 12) or 128,
            vendorId = 0x5143,
            deviceId = 0x43050a01,
            deviceName = "Adreno (TM) 740",
            extensions = listOf("VK_KHR_swapchain"),
            features = mapOf("textureCompressionBC" to true),
            limits = mapOf("maxPushDescriptors" to 32),
        )

    @Test
    fun aRequestRoundTrips() {
        val request = CheckRequest(CONTRACT_VERSION, listOf(turnip))
        assertEquals(request, BenchJson.decodeRequest(BenchJson.encode(request)))
    }

    @Test
    fun aReportRoundTrips() {
        val report =
            BenchReport(
                contractVersion = CONTRACT_VERSION,
                benchVersion = "0.0.0",
                busy = true,
                packages =
                    listOf(
                        PackageState(STOCK_ID, null, Phase.DONE, outcome = CheckOutcome.Loads(stockProperties)),
                        PackageState(
                            turnip.id,
                            turnip,
                            Phase.DONE,
                            outcome = CheckOutcome.Fails("the zip has no meta.json"),
                        ),
                        PackageState(
                            "other",
                            turnip.copy(name = "other.zip"),
                            Phase.DOWNLOADING,
                            downloadedBytes = 1024,
                        ),
                    ),
            )
        assertEquals(report, BenchJson.decodeReport(BenchJson.encode(report)))
    }

    @Test
    fun anOutcomeNamesItsKind() {
        val report =
            BenchReport(
                CONTRACT_VERSION,
                "0.0.0",
                busy = false,
                packages = listOf(PackageState(turnip.id, turnip, Phase.DONE, outcome = CheckOutcome.Fails("x"))),
            )
        assertTrue(""""kind":"fails"""" in BenchJson.encode(report))
    }

    @Test
    fun aReportWithAFieldAddedLaterStillReads() {
        val text = """{"contractVersion":1,"benchVersion":"0.0.0","busy":false,"packages":[],"later":1}"""
        assertEquals(BenchReport(1, "0.0.0", busy = false, packages = emptyList()), BenchJson.decodeReport(text))
    }

    @Test
    fun aPackageIdIsSourceReleaseAndName() {
        assertEquals("k11mch1/v26.0.0_R8/Turnip_v26.0.0_R8.zip", turnip.id)
    }

    @Test
    fun versionTextReadsQualcommAndVulkanVersions() {
        assertEquals("512.676.53", vulkanVersionText((512L shl 22) or (676L shl 12) or 53))
        assertEquals("1.3.128", vulkanVersionText((1L shl 22) or (3L shl 12) or 128))
    }
}
