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

    @Test
    fun theDefaultWorkIsThePlainFrame() {
        val work = WorkDescription()
        assertEquals(RenderApi.RENDER_PASS, work.renderApi)
        assertEquals(false, work.generalLayouts)
        assertEquals(
            0,
            work.postPasses + work.barriersPerFrame + work.bindlessTextureSlots + work.occlusionQueriesPerFrame,
        )
        assertEquals(Descriptors.MATERIAL_SETS, work.descriptors)
        assertEquals(
            listOf(false, false, true, false),
            listOf(work.descriptorLock, work.dynamicState, work.dynamicStateFilter, work.resetDepthStencilPerPass),
        )
        assertEquals(VertexInput.BAKED, work.vertexInput)
        assertEquals(1, work.vertexLayouts)
        assertEquals(
            listOf(false, false, false),
            listOf(work.depthPrepass, work.depthOnlyBlend, work.pipelineLibraries),
        )
        assertEquals(listOf(0, 4, 0), listOf(work.backgroundCompileThreads, work.compileSlots, work.prewarmThreads))
        assertEquals(Sync.FENCE, work.sync)
        assertEquals(
            listOf(false, false, true),
            listOf(work.recordingThread, work.presentCopy, work.presentWaitsWithHostTimeline),
        )
        assertEquals(ShaderShape.PLAIN, work.shaderShape)
        assertEquals(20 to 140, work.shaderKilobytesMin to work.shaderKilobytesMax)
        assertEquals(emptyMap(), work.environment)
        assertNull(work.problem())
        val stepTwo =
            """{"contractVersion":2,"driver":null,"work":{"width":1920,"height":1080,"targetFps":60,""" +
                """"presentMode":"FIFO","swapchainImages":3,"framesInFlight":2,"trianglesPerDraw":128,""" +
                """"geometryPasses":4,"pipelines":96,""" +
                """"basePipelines":24,"shaderSteps":16,"uniformBytesPerDraw":256,"submitsPerFrame":2}}"""
        assertEquals(SceneVisit(2, null, WorkDescription()), BenchJson.decodeVisit(stepTwo))
    }

    @Test
    fun eachNewRangeIsChecked() {
        val plain = WorkDescription()
        val cases =
            listOf(
                Triple(plain.copy(postPasses = -1), plain.copy(postPasses = 129), "postPasses must be from 0 to 128"),
                Triple(
                    plain.copy(barriersPerFrame = -1),
                    plain.copy(barriersPerFrame = 1025),
                    "barriersPerFrame must be from 0 to 1024",
                ),
                Triple(
                    plain.copy(vertexLayouts = 0),
                    plain.copy(vertexLayouts = 7),
                    "vertexLayouts must be from 1 to 6",
                ),
                Triple(
                    plain.copy(backgroundCompileThreads = -1),
                    plain.copy(backgroundCompileThreads = 5),
                    "backgroundCompileThreads must be from 0 to 4",
                ),
                Triple(plain.copy(compileSlots = 0), plain.copy(compileSlots = 9), "compileSlots must be from 1 to 8"),
                Triple(
                    plain.copy(prewarmThreads = -1),
                    plain.copy(prewarmThreads = 9),
                    "prewarmThreads must be from 0 to 8",
                ),
                Triple(
                    plain.copy(occlusionQueriesPerFrame = -1),
                    plain.copy(occlusionQueriesPerFrame = 4097),
                    "occlusionQueriesPerFrame must be from 0 to 4096",
                ),
                Triple(
                    plain.copy(shaderKilobytesMin = 19),
                    plain.copy(shaderKilobytesMin = 257, shaderKilobytesMax = 257),
                    "shaderKilobytesMin must be from 20 to 256",
                ),
                Triple(
                    plain.copy(shaderKilobytesMax = 19),
                    plain.copy(shaderKilobytesMax = 257),
                    "shaderKilobytesMax must be from 20 to 256",
                ),
            )
        cases.forEach { (low, high, problem) ->
            assertEquals(problem, low.problem())
            assertEquals(problem, high.problem())
        }
        assertEquals(
            "shaderKilobytesMax must be from 60 to 256",
            plain.copy(shaderKilobytesMin = 60, shaderKilobytesMax = 59).problem(),
        )
        val slots = "bindlessTextureSlots must be 0 or from 64 to 1048576"
        assertEquals(slots, plain.copy(bindlessTextureSlots = 63).problem())
        assertEquals(slots, plain.copy(bindlessTextureSlots = 1_048_577).problem())
        val translated = plain.copy(shaderShape = ShaderShape.TRANSLATED, descriptors = Descriptors.PUSH)
        assertNull(translated.copy(bindlessTextureSlots = 64).problem())
    }

    @Test
    fun dynamicRenderingNeedsGeneralLayouts() =
        assertEquals(
            "renderApi DYNAMIC_RENDERING needs generalLayouts",
            WorkDescription(renderApi = RenderApi.DYNAMIC_RENDERING).problem(),
        )

    @Test
    fun dynamicVertexInputNeedsDynamicState() =
        assertEquals(
            "vertexInput DYNAMIC needs dynamicState",
            WorkDescription(vertexInput = VertexInput.DYNAMIC).problem(),
        )

    @Test
    fun resettingDepthStencilNeedsDynamicState() =
        assertEquals(
            "resetDepthStencilPerPass needs dynamicState",
            WorkDescription(resetDepthStencilPerPass = true).problem(),
        )

    @Test
    fun anEnvironmentKeyOutsideTheListIsAProblem() =
        assertEquals(
            "environment can't set LD_PRELOAD",
            WorkDescription(environment = mapOf("LD_PRELOAD" to "x.so")).problem(),
        )

    @Test
    fun anEnvironmentValueWithASpaceIsAProblem() {
        assertEquals(
            "environment's TU_DEBUG has a character it can't take",
            WorkDescription(environment = mapOf("TU_DEBUG" to "sysmem flushall")).problem(),
        )
        assertNull(WorkDescription(environment = mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=0")).problem())
    }

    @Test
    fun aPeanutsShapedWorkRoundTrips() {
        val work =
            WorkDescription(
                renderApi = RenderApi.DYNAMIC_RENDERING,
                generalLayouts = true,
                postPasses = 79,
                barriersPerFrame = 265,
                descriptors = Descriptors.SETS_PER_DRAW,
                descriptorLock = true,
                bindlessTextureSlots = 1_048_576,
                dynamicState = true,
                dynamicStateFilter = false,
                vertexInput = VertexInput.DYNAMIC,
                vertexLayouts = 3,
                resetDepthStencilPerPass = true,
                depthPrepass = true,
                depthOnlyBlend = true,
                pipelineLibraries = true,
                backgroundCompileThreads = 2,
                compileSlots = 1,
                prewarmThreads = 4,
                occlusionQueriesPerFrame = 300,
                sync = Sync.TIMELINE_PROBED,
                recordingThread = true,
                presentCopy = true,
                presentWaitsWithHostTimeline = false,
                shaderShape = ShaderShape.TRANSLATED,
                shaderKilobytesMin = 30,
                shaderKilobytesMax = 120,
                environment = mapOf("IR3_SHADER_DEBUG" to "nopreamble"),
            )
        assertNull(work.problem())
        val visit = SceneVisit(CONTRACT_VERSION, null, work)
        assertEquals(visit, BenchJson.decodeVisit(BenchJson.encode(visit)))
    }

    @Test
    fun pushedAndPerDrawSetsNeedTranslatedShaders() {
        assertEquals(
            "descriptors PUSH needs shaderShape TRANSLATED",
            WorkDescription(descriptors = Descriptors.PUSH).problem(),
        )
        assertEquals(
            "descriptors SETS_PER_DRAW needs shaderShape TRANSLATED",
            WorkDescription(descriptors = Descriptors.SETS_PER_DRAW).problem(),
        )
    }

    @Test
    fun translatedShadersNeedPushedOrPerDrawSets() =
        assertEquals(
            "shaderShape TRANSLATED needs descriptors PUSH or SETS_PER_DRAW",
            WorkDescription(shaderShape = ShaderShape.TRANSLATED, bindlessTextureSlots = 64).problem(),
        )

    @Test
    fun translatedShadersNeedTheBindlessSet() =
        assertEquals(
            "shaderShape TRANSLATED needs bindlessTextureSlots",
            WorkDescription(shaderShape = ShaderShape.TRANSLATED, descriptors = Descriptors.PUSH).problem(),
        )

    @Test
    fun translatedShadersNeedRoomForTheTextureIndex() {
        val translated =
            WorkDescription(
                shaderShape = ShaderShape.TRANSLATED,
                descriptors = Descriptors.PUSH,
                bindlessTextureSlots = 64,
            )
        assertEquals(
            "shaderShape TRANSLATED needs uniformBytesPerDraw of 80 or more",
            translated.copy(uniformBytesPerDraw = 79).problem(),
        )
        assertNull(translated.copy(uniformBytesPerDraw = 80).problem())
    }

    @Test
    fun theDepthPrepassNeedsTranslatedShaders() =
        assertEquals("depthPrepass needs shaderShape TRANSLATED", WorkDescription(depthPrepass = true).problem())

    @Test
    fun theBindlessSetNeedsTranslatedShaders() =
        assertEquals(
            "bindlessTextureSlots needs shaderShape TRANSLATED",
            WorkDescription(bindlessTextureSlots = 64).problem(),
        )

    @Test
    fun generalLayoutsAndPostPassesNeedDynamicRendering() {
        assertEquals(
            "generalLayouts needs renderApi DYNAMIC_RENDERING",
            WorkDescription(generalLayouts = true).problem(),
        )
        assertEquals("postPasses needs renderApi DYNAMIC_RENDERING", WorkDescription(postPasses = 1).problem())
        assertNull(
            WorkDescription(renderApi = RenderApi.DYNAMIC_RENDERING, generalLayouts = true, postPasses = 1).problem(),
        )
    }

    @Test
    fun theContractIsVersion3() = assertEquals(3, CONTRACT_VERSION)
}
