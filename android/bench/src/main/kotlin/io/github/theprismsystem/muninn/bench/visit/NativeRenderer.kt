package io.github.theprismsystem.muninn.bench.visit

import android.view.Surface
import io.github.theprismsystem.muninn.bench.DeviceOnly
import java.nio.ByteBuffer

/** What NativeRenderer.frame answers when the driver failed; NativeRenderer.error says why. */
private const val FAILED = -2L

/** The native renderer in renderer_jni.cpp. Loading the library here keeps JVM tests off it. */
@DeviceOnly
object NativeRenderer {
    init {
        System.loadLibrary("muninnbench")
    }

    /**
     * Loads the driver (paths: native library folder, temporary folder, driver folder and library
     * name, the last two empty for the phone's own driver) and the scene packed by packScene.
     * Answers with JSON that parseOpened reads.
     */
    external fun create(
        surface: Surface,
        paths: Array<String>,
        buffers: Array<ByteBuffer>,
        ints: IntArray,
        floats: FloatArray,
    ): String

    external fun frame(
        handle: Long,
        pose: FloatArray,
        pipelinesInUse: Int,
        seconds: Float,
    ): Long

    external fun pipelinesBuilt(handle: Long): Int

    /** False when the build failed; error says why. */
    external fun buildPipelines(handle: Long): Boolean

    external fun error(handle: Long): String

    external fun destroy(handle: Long)
}

/** An open native renderer, seen as the visit loop's Renderer. */
@DeviceOnly
class NativeSceneRenderer(
    private val handle: Long,
) : Renderer,
    AutoCloseable {
    override fun frame(
        pose: FloatArray,
        pipelinesInUse: Int,
        seconds: Float,
    ): Long {
        val answer = NativeRenderer.frame(handle, pose, pipelinesInUse, seconds)
        if (answer == FAILED) throw RendererFailure(NativeRenderer.error(handle))
        return answer
    }

    override val pipelinesBuilt: Int
        get() = NativeRenderer.pipelinesBuilt(handle)

    override fun buildPipelines() {
        if (!NativeRenderer.buildPipelines(handle)) throw RendererFailure(NativeRenderer.error(handle))
    }

    override fun close() = NativeRenderer.destroy(handle)
}
