package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PresentMode
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.bench.scene.Draw
import io.github.theprismsystem.muninn.bench.scene.SceneData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.nio.ByteBuffer

/**
 * The scene as the native renderer reads it, in this order (renderer_jni.cpp reads the same):
 * - buffers: vertices, indices, then one per texture with its levels back to back.
 * - ints: the work's width, height, present mode (0 FIFO, 1 MAILBOX), swapchain images,
 *   frames in flight, geometry passes, pipelines, shader steps, uniform bytes per draw and
 *   submits per frame; then the Peanuts switches in WorkDescription's order from renderApi to
 *   shaderKilobytesMax, with basePipelines after prewarmThreads, enums as ordinals and booleans
 *   as 0 or 1; then the mesh, draw and texture counts; per mesh its texture; per draw
 *   its first index, index count, vertex offset and mesh; per texture its width, height and
 *   level count, then per level its width, height, offset and size.
 * - floats: the light's direction, the bounds' min and max, then 16 per mesh (its transform).
 */
class NativeScene(
    val buffers: Array<ByteBuffer>,
    val ints: IntArray,
    val floats: FloatArray,
)

fun packScene(
    scene: SceneData,
    draws: List<Draw>,
    work: WorkDescription,
): NativeScene {
    val ints = mutableListOf<Int>()
    with(work) {
        val mode = if (presentMode == PresentMode.MAILBOX) 1 else 0
        ints += listOf(width, height, mode, swapchainImages, framesInFlight, geometryPasses)
        ints += listOf(pipelines, shaderSteps, uniformBytesPerDraw, submitsPerFrame)
        ints += listOf(renderApi.ordinal, flag(generalLayouts), postPasses, barriersPerFrame, descriptors.ordinal)
        ints += listOf(flag(descriptorLock), bindlessTextureSlots, flag(dynamicState), flag(dynamicStateFilter))
        ints += listOf(vertexInput.ordinal, vertexLayouts, flag(resetDepthStencilPerPass), flag(depthPrepass))
        ints += listOf(flag(depthOnlyBlend), flag(pipelineLibraries), backgroundCompileThreads, compileSlots)
        ints += listOf(prewarmThreads, basePipelines, occlusionQueriesPerFrame, sync.ordinal, flag(recordingThread))
        ints += listOf(flag(presentCopy), flag(presentWaitsWithHostTimeline), shaderShape.ordinal)
        ints += listOf(shaderKilobytesMin, shaderKilobytesMax)
    }
    ints += listOf(scene.meshes.size, draws.size, scene.textures.size)
    scene.meshes.forEach { ints += scene.materialTextures[it.material] }
    draws.forEach { ints += listOf(it.firstIndex, it.indexCount, it.vertexOffset, it.mesh) }
    scene.textures.forEach { texture ->
        ints += listOf(texture.width, texture.height, texture.levels.size)
        texture.levels.forEach { ints += listOf(it.width, it.height, it.offset, it.size) }
    }
    val floats = mutableListOf<Float>()
    floats += scene.lightDirection.toList() + scene.bounds.min.toList() + scene.bounds.max.toList()
    scene.meshes.forEach { floats += it.transform.toList() }
    val buffers = listOf(scene.geometry.vertices, scene.geometry.indices) + scene.textures.map { it.data }
    return NativeScene(buffers.toTypedArray(), ints.toIntArray(), floats.toFloatArray())
}

private fun flag(on: Boolean) = if (on) 1 else 0

/** What creating the native renderer answered. */
sealed interface Opened {
    data class Ready(
        val handle: Long,
        val properties: DriverProperties,
    ) : Opened

    data class Failed(
        val reason: String,
    ) : Opened
}

private val json = Json { ignoreUnknownKeys = true }
private val unreadable = Opened.Failed("the renderer answered with something unreadable")

/** Reads `{"handle":"<n>","properties":{...}}` or `{"error":"..."}`. */
fun parseOpened(text: String): Opened =
    try {
        val element = json.parseToJsonElement(text) as? JsonObject
        val error = (element?.get("error") as? JsonPrimitive)?.contentOrNull
        val handle = (element?.get("handle") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
        val properties = element?.get("properties")
        when {
            error != null -> Opened.Failed(error)
            handle == null || properties == null -> unreadable
            else -> Opened.Ready(handle, json.decodeFromJsonElement(DriverProperties.serializer(), properties))
        }
    } catch (_: IllegalArgumentException) {
        // SerializationException is one of these.
        unreadable
    }
