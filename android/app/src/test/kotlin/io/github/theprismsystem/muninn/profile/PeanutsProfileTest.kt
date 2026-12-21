package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.Descriptors
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.RenderApi
import io.github.theprismsystem.muninn.bench.contract.ShaderShape
import io.github.theprismsystem.muninn.bench.contract.Sync
import io.github.theprismsystem.muninn.bench.contract.VertexInput
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SONIC = "sonic-x-shadow-generations"

fun work(
    driver: DriverProperties,
    game: String? = SONIC,
    stock: DriverProperties = thorStock,
    targetFps: Int = 60,
): WorkDescription {
    val answer = PeanutsProfile.work(driver, stock, game, targetFps)
    check(answer is ProfileWork.Runs) { "refused: $answer" }
    return answer.work
}

class PeanutsProfileTest {
    @Test
    fun onTheThorsStockDriverPeanutsTakesItsOldQualcommPaths() {
        val stock = work(thorStock)
        assertEquals(VertexInput.BAKED, stock.vertexInput)
        assertEquals(3, stock.vertexLayouts)
        assertFalse(stock.dynamicStateFilter)
        assertTrue(stock.dynamicState)
        assertTrue(stock.descriptorLock)
        assertTrue(stock.depthOnlyBlend)
        assertTrue(stock.resetDepthStencilPerPass)
        assertEquals(0, stock.prewarmThreads)
        assertEquals(4, stock.compileSlots)
        assertEquals(Descriptors.PUSH, stock.descriptors)
        assertFalse(stock.pipelineLibraries)
        assertEquals(emptyMap(), stock.environment)
    }

    @Test
    fun onTurnipPeanutsLinksLibrariesAndCompilesOneAtATime() {
        val turnip = work(thorTurnip)
        assertEquals(VertexInput.DYNAMIC, turnip.vertexInput)
        assertTrue(turnip.dynamicStateFilter)
        assertFalse(turnip.descriptorLock)
        assertFalse(turnip.depthOnlyBlend)
        assertTrue(turnip.resetDepthStencilPerPass)
        assertTrue(turnip.pipelineLibraries)
        assertEquals(1, turnip.compileSlots)
        assertEquals(4, turnip.prewarmThreads)
        assertEquals(mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=0"), turnip.environment)
    }

    @Test
    fun aNewerStockDriverGetsTheUbwcHint() =
        assertEquals(
            mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=1"),
            work(thorTurnip, stock = thorStock.copy(driverVersion = version(512, 762, 0))).environment,
        )

    @Test
    fun turnipOnAnotherGpuGetsNoHint() =
        assertEquals(emptyMap(), work(thorTurnip.copy(deviceId = 0x06050001)).environment)

    @Test
    fun aQualcommPackageFrom800IsntOld() {
        val package840 = work(qualcomm840Package)
        assertEquals(VertexInput.DYNAMIC, package840.vertexInput)
        assertTrue(package840.dynamicStateFilter)
        assertFalse(package840.descriptorLock)
        assertEquals(4, package840.prewarmThreads)
        assertEquals(4, package840.compileSlots)
    }

    @Test
    fun aDriverWithoutLibrariesGetsWholePipelines() =
        assertFalse(
            work(
                thorTurnip.copy(limits = thorTurnip.limits + ("graphicsPipelineLibraryFastLinking" to 0L)),
            ).pipelineLibraries,
        )

    @Test
    fun aDriverWithFewPushDescriptorsUsesSetsPerDraw() {
        val few = thorTurnip.copy(limits = thorTurnip.limits + ("maxPushDescriptors" to 3L))
        assertEquals(Descriptors.SETS_PER_DRAW, work(few).descriptors)
        val none = thorTurnip.copy(extensions = thorTurnip.extensions - "VK_KHR_push_descriptor")
        assertEquals(Descriptors.SETS_PER_DRAW, work(none).descriptors)
    }

    @Test
    fun aDriverBelowVulkan13IsRefused() =
        assertEquals(
            ProfileWork.Refused("Peanuts Native needs Vulkan 1.3"),
            PeanutsProfile.work(old11Driver, thorStock, SONIC, 60),
        )

    @Test
    fun aDriverWithoutUpdateAfterBindIsRefused() {
        val without = thorStock.copy(features = thorStock.features + ("runtimeDescriptorArray" to false))
        assertEquals(
            ProfileWork.Refused("Peanuts Native needs update-after-bind textures"),
            PeanutsProfile.work(without, thorStock, SONIC, 60),
        )
    }

    @Test
    fun theFrameIsAHundredPasses() {
        val stock = work(thorStock)
        assertEquals(100, 1 + stock.geometryPasses + 1 + 1 + 7 + stock.postPasses + 1)
        assertEquals(RenderApi.DYNAMIC_RENDERING, stock.renderApi)
        assertTrue(stock.generalLayouts)
        assertEquals(265, stock.barriersPerFrame)
        assertEquals(1920 to 1080, stock.width to stock.height)
        assertEquals(96, stock.trianglesPerDraw)
        assertEquals(240 to 120, stock.pipelines to stock.basePipelines)
        assertEquals(2560, stock.uniformBytesPerDraw)
        assertEquals(6, stock.submitsPerFrame)
        assertEquals(1_048_256, stock.bindlessTextureSlots)
        assertTrue(stock.depthPrepass)
        assertEquals(2, stock.backgroundCompileThreads)
        assertEquals(300, stock.occlusionQueriesPerFrame)
        assertEquals(Sync.TIMELINE_PROBED, stock.sync)
        assertTrue(stock.recordingThread)
        assertTrue(stock.presentCopy)
        assertTrue(stock.presentWaitsWithHostTimeline)
        assertEquals(ShaderShape.TRANSLATED, stock.shaderShape)
        assertEquals(20 to 140, stock.shaderKilobytesMin to stock.shaderKilobytesMax)
    }

    @Test
    fun theBindlessSetFollowsTheDriversLimit() {
        val small =
            thorStock.copy(
                limits =
                    thorStock.limits + ("maxDescriptorSetUpdateAfterBindSampledImages" to 500_000L),
            )
        assertEquals(499_680, work(small).bindlessTextureSlots)
    }

    @Test
    fun aDriverWithTooFewTextureSlotsIsRefused() {
        val few =
            thorStock.copy(
                limits =
                    thorStock.limits + ("maxPerStageDescriptorUpdateAfterBindSampledImages" to 100L),
            )
        assertEquals(
            ProfileWork.Refused("Peanuts Native needs update-after-bind textures"),
            PeanutsProfile.work(few, thorStock, SONIC, 60),
        )
    }

    @Test
    fun theOwnersTargetIsKeptWithoutACap() = assertEquals(45, work(thorTurnip, targetFps = 45).targetFps)

    @Test
    fun everyWorkHasNoProblem() =
        listOf(thorStock, thorTurnip, qualcomm840Package).forEach { driver ->
            PEANUTS_GAMES.map { it.catalogId }.plus(SONIC).forEach { game ->
                assertNull(work(driver, game).problem(), "${driver.driverName} on $game")
            }
        }

    @Test
    fun peanutsIsTheProfileForItsPlayer() {
        assertEquals(PeanutsProfile, Profiles.forPlayer("peanuts-native"))
        assertNull(Profiles.forPlayer("eden-duo"))
        assertNull(Profiles.forPlayer(null))
        assertEquals("f96bf82", PeanutsProfile.writtenFor)
        assertEquals("0.2.0", PeanutsProfile.playerVersion)
        assertFalse(PeanutsProfile.checked)
    }
}
