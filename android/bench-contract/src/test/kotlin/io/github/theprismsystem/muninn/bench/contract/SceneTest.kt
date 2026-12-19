package io.github.theprismsystem.muninn.bench.contract

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneTest {
    private val turnip =
        PackageRef(
            source = "purple",
            release = "T31v2",
            name = "Turnip_T31v2.zip",
            url = "https://github.com/example/drivers/releases/download/T31v2/Turnip_T31v2.zip",
            sizeBytes = 12_582_912,
            sha256 = "cd".repeat(32),
        )

    private val properties =
        DriverProperties(
            driverId = 18,
            driverVersion = (26L shl 22) or (99L shl 12) or 99,
            driverName = "turnip Mesa driver",
            driverInfo = "made up",
            apiVersion = (1L shl 22) or (4L shl 12) or 368,
            vendorId = 0x5143,
            deviceId = 0x43050a01,
            deviceName = "Turnip Adreno (TM) 740",
            extensions = listOf("VK_KHR_swapchain"),
            features = mapOf("textureCompressionASTC_LDR" to true),
            limits = mapOf("subgroupSize" to 64),
        )

    @Test
    fun aPlainWorkDescriptionHasNoProblem() = assertNull(WorkDescription().problem())

    @Test
    fun aZeroDrawSizeIsAProblem() =
        assertEquals("trianglesPerDraw must be from 1 to 65536", WorkDescription(trianglesPerDraw = 0).problem())

    @Test
    fun moreBasePipelinesThanPipelinesIsAProblem() =
        assertEquals("basePipelines must be from 1 to 8", WorkDescription(pipelines = 8, basePipelines = 9).problem())

    @Test
    fun theFirstProblemIsNamed() =
        assertEquals("width must be from 64 to 3840", WorkDescription(width = 0, targetFps = 0).problem())

    @Test
    fun aVisitRoundTrips() {
        val visit =
            SceneVisit(
                CONTRACT_VERSION,
                turnip,
                WorkDescription(targetFps = 30, presentMode = PresentMode.MAILBOX, pipelines = 200),
                warmUpSeconds = 5,
                measuredSeconds = 20,
            )
        assertEquals(visit, BenchJson.decodeVisit(BenchJson.encode(visit)))
    }

    @Test
    fun aStockVisitHasNoDriver() {
        val text = BenchJson.encode(SceneVisit(CONTRACT_VERSION, null, WorkDescription()))
        assertNull(BenchJson.decodeVisit(text).driver)
    }

    @Test
    fun aVisitDefaultsToTenAndFortySeconds() {
        val visit = SceneVisit(CONTRACT_VERSION, null, WorkDescription())
        assertEquals(10 to 40, visit.warmUpSeconds to visit.measuredSeconds)
    }

    @Test
    fun everyEventRoundTrips() {
        val events =
            listOf(
                SceneEvent.Started,
                SceneEvent.Loaded(properties),
                SceneEvent.Warming(PassKind.FIRST, 1_000),
                SceneEvent.Measuring(PassKind.FIRST, 2_000, 3_000),
                SceneEvent.PassDone(PassKind.STEADY, 2_400, 9_800_000, 0),
                SceneEvent.PassDone(PassKind.FIRST, 2_390, null, 96),
                SceneEvent.Failed("device lost"),
                SceneEvent.Interrupted,
                SceneEvent.Done,
            )
        events.forEach { assertEquals(it, BenchJson.decodeEvent(BenchJson.encode(it))) }
    }

    @Test
    fun everyPrepareStateRoundTrips() {
        val states = listOf(PrepareState.Downloading("the scene", 5, 10), PrepareState.Ready, PrepareState.Failed("no"))
        states.forEach { assertEquals(it, BenchJson.decodePrepare(BenchJson.encode(it))) }
    }

    @Test
    fun anEventCarriesItsKind() =
        assertTrue("\"kind\":\"measuring\"" in BenchJson.encode(SceneEvent.Measuring(PassKind.STEADY, 1, 2)))

    @Test
    fun unknownFieldsAreIgnored() =
        assertEquals(
            SceneEvent.Warming(PassKind.STEADY, 7),
            BenchJson.decodeEvent("""{"kind":"warming","pass":"STEADY","startNs":7,"later":true}"""),
        )
}
