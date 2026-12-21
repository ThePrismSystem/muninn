package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.contract.Descriptors
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.RenderApi
import io.github.theprismsystem.muninn.bench.contract.ShaderShape
import io.github.theprismsystem.muninn.bench.contract.Sync
import io.github.theprismsystem.muninn.bench.contract.VertexInput
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.bench.scene.Bounds
import io.github.theprismsystem.muninn.bench.scene.KtxLevel
import io.github.theprismsystem.muninn.bench.scene.KtxTexture
import io.github.theprismsystem.muninn.bench.scene.SceneData
import io.github.theprismsystem.muninn.bench.scene.SceneGeometry
import io.github.theprismsystem.muninn.bench.scene.SceneMesh
import io.github.theprismsystem.muninn.bench.scene.splitDraws
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.test.assertEquals
import kotlin.test.assertSame

class NativeSceneTest {
    private val vertices = ByteBuffer.allocateDirect(7 * 32)
    private val indices = ByteBuffer.allocateDirect(9 * 4)
    private val levels = ByteBuffer.allocateDirect(80)
    private val texture = KtxTexture(16, 16, listOf(KtxLevel(16, 16, 0, 64), KtxLevel(8, 8, 64, 16)), levels)
    private val scene =
        SceneData(
            geometry = SceneGeometry(vertices, 7, indices, 9),
            meshes =
                listOf(
                    SceneMesh(0, 6, 0, 1, FloatArray(16) { it.toFloat() }),
                    SceneMesh(6, 3, 4, 0, FloatArray(16) { 100f + it }),
                ),
            materialTextures = listOf(0, 0),
            textures = listOf(texture),
            lightDirection = floatArrayOf(0.5f, -0.8f, 0f),
            bounds = Bounds(floatArrayOf(-1f, -2f, -3f), floatArrayOf(4f, 5f, 6f)),
        )
    private val draws = splitDraws(scene.meshes, trianglesPerDraw = 1)
    private val packed = packScene(scene, draws, WorkDescription())

    @Test
    fun intsStartWithTheWork() = assertEquals(listOf(1920, 1080, 0, 3, 2, 4, 96, 16, 256, 2), packed.ints.take(10))

    @Test
    fun mailboxIsOne() =
        assertEquals(
            1,
            packScene(
                scene,
                draws,
                WorkDescription(presentMode = io.github.theprismsystem.muninn.bench.contract.PresentMode.MAILBOX),
            ).ints[2],
        )

    @Test
    fun theNewWorkFieldsFollowTheOldOnes() {
        val work =
            WorkDescription(
                renderApi = RenderApi.DYNAMIC_RENDERING,
                generalLayouts = true,
                postPasses = 79,
                barriersPerFrame = 265,
                descriptors = Descriptors.SETS_PER_DRAW,
                descriptorLock = true,
                bindlessTextureSlots = 4096,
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
                basePipelines = 20,
                occlusionQueriesPerFrame = 300,
                sync = Sync.TIMELINE_PROBED,
                recordingThread = true,
                presentCopy = true,
                presentWaitsWithHostTimeline = false,
                shaderShape = ShaderShape.TRANSLATED,
                shaderKilobytesMin = 30,
                shaderKilobytesMax = 120,
            )
        val ints = packScene(scene, draws, work).ints.toList()
        assertEquals(
            listOf(1, 1, 79, 265, 2, 1, 4096, 1, 0, 1, 3, 1, 1, 1, 1, 2, 1, 4, 20, 300, 2, 1, 1, 0, 1, 30, 120),
            ints.subList(10, 37),
        )
        assertEquals(listOf(2, 3, 1), ints.subList(37, 40))
    }

    @Test
    fun thePlainFramesNewFieldsAreTheirDefaults() =
        assertEquals(
            listOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 4, 0, 24, 0, 0, 0, 0, 1, 0, 20, 140),
            packed.ints.toList().subList(10, 37),
        )

    @Test
    fun theCountsFollowTheWork() = assertEquals(listOf(2, 3, 1), packed.ints.toList().subList(37, 40))

    @Test
    fun eachMeshNamesItsTexture() = assertEquals(listOf(0, 0), packed.ints.toList().subList(40, 42))

    @Test
    fun drawsFollowTheMeshTextures() =
        assertEquals(listOf(0, 3, 0, 0, 3, 3, 0, 0, 6, 3, 4, 1), packed.ints.toList().subList(42, 54))

    @Test
    fun eachLevelIsListed() =
        assertEquals(listOf(16, 16, 2, 16, 16, 0, 64, 8, 8, 64, 16), packed.ints.toList().subList(54, packed.ints.size))

    @Test
    fun floatsCarryLightBoundsAndTransforms() {
        assertEquals(9 + 16 * 2, packed.floats.size)
        assertEquals(listOf(0.5f, -0.8f, 0f, -1f, -2f, -3f, 4f, 5f, 6f), packed.floats.take(9))
        assertEquals(15f, packed.floats[9 + 15])
        assertEquals(100f, packed.floats[9 + 16])
    }

    @Test
    fun buffersAreVerticesIndicesThenTextures() {
        assertEquals(3, packed.buffers.size)
        assertSame(vertices, packed.buffers[0])
        assertSame(indices, packed.buffers[1])
        assertSame(levels, packed.buffers[2])
    }

    @Test
    fun readsAnOpenedRenderer() {
        val properties =
            DriverProperties(
                8,
                1,
                "Qualcomm",
                "info",
                2,
                0x5143,
                3,
                "Adreno (TM) 740",
                listOf("VK_KHR_swapchain"),
                emptyMap(),
                emptyMap(),
            )
        val text =
            """{"handle":"42","properties":{"driverId":8,"driverVersion":1,""" +
                """"driverName":"Qualcomm","driverInfo":"info",""" +
                """"apiVersion":2,"vendorId":20803,"deviceId":3,"deviceName":"Adreno (TM) 740",""" +
                """"extensions":["VK_KHR_swapchain"],"features":{},"limits":{}}}"""
        assertEquals(Opened.Ready(42, properties), parseOpened(text))
    }

    @Test
    fun readsAFailure() = assertEquals(Opened.Failed("no ASTC"), parseOpened("""{"error":"no ASTC"}"""))

    @Test
    fun anUnreadableAnswerFails() =
        assertEquals(Opened.Failed("the renderer answered with something unreadable"), parseOpened("not json"))
}
