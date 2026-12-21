package io.github.theprismsystem.muninn.bench.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// A visit: Muninn Bench draws the scene on one driver, in a process of its own, while Muninn
// times its frames from SurfaceFlinger. Muninn prepares the visit through BenchService, then
// starts VISIT_ACTIVITY with the SceneVisit under KEY_JSON and a Messenger under
// KEY_MESSENGER, which gets the visit's SceneEvents.

/** Muninn to Muninn Bench: a SceneVisit to download the scene and the driver for. */
const val MSG_PREPARE = 4

/** Muninn Bench to Muninn: a PrepareState, sent to the MSG_PREPARE's own replyTo. */
const val MSG_PREPARING = 5

/** A visit to Muninn: a SceneEvent, with replyTo set to the visit's own Messenger. */
const val MSG_SCENE_EVENT = 6

/** Muninn to Muninn Bench: end any visit still running. */
const val MSG_CLEAR = 7

const val KEY_MESSENGER = "messenger"

const val VISIT_ACTIVITY = "io.github.theprismsystem.muninn.bench.visit.VisitActivity"

private const val MIN_SIZE = 64
private const val MAX_SIZE = 3840
private const val MIN_FPS = 10
private const val MAX_FPS = 120
private const val MIN_IMAGES = 2
private const val MAX_IMAGES = 4
private const val MAX_FRAMES_IN_FLIGHT = 3
private const val MAX_DRAW_TRIANGLES = 65_536
private const val MAX_PASSES = 256
private const val MAX_PIPELINES = 4096
private const val MAX_SHADER_STEPS = 256
private const val MIN_UNIFORM_BYTES = 64
private const val TRANSLATED_MIN_UNIFORM_BYTES = 80
private const val MAX_UNIFORM_BYTES = 65_536
private const val MAX_SUBMITS = 16

private const val DEFAULT_WIDTH = 1920
private const val DEFAULT_HEIGHT = 1080
private const val DEFAULT_FPS = 60
private const val DEFAULT_IMAGES = 3
private const val DEFAULT_FRAMES_IN_FLIGHT = 2
private const val DEFAULT_DRAW_TRIANGLES = 128
private const val DEFAULT_PASSES = 4
private const val DEFAULT_PIPELINES = 96
private const val DEFAULT_BASE_PIPELINES = 24
private const val DEFAULT_SHADER_STEPS = 16
private const val DEFAULT_UNIFORM_BYTES = 256
private const val DEFAULT_SUBMITS = 2
private const val MAX_POST_PASSES = 128
private const val MAX_BARRIERS = 1024
private const val MIN_BINDLESS_SLOTS = 64
private const val MAX_BINDLESS_SLOTS = 1_048_576

// Every order of a vertex's three attributes.
private const val MAX_VERTEX_LAYOUTS = 6
private const val MAX_BACKGROUND_THREADS = 4
private const val MAX_COMPILE_SLOTS = 8
private const val DEFAULT_COMPILE_SLOTS = 4
private const val MAX_PREWARM_THREADS = 8
private const val MAX_QUERIES = 4096
private const val MIN_SHADER_KILOBYTES = 20
private const val MAX_SHADER_KILOBYTES = 256
private const val DEFAULT_SHADER_KILOBYTES_MAX = 140

/** What a visit may set in its process's environment before the driver loads: Turnip's switches only. */
private val ENVIRONMENT_KEYS = setOf("TU_DEBUG", "IR3_SHADER_DEBUG", "FD_DEV_FEATURES")
private val ENVIRONMENT_VALUE = Regex("[A-Za-z0-9_,=.:-]+")

private const val DEFAULT_WARM_UP_SECONDS = 10
private const val DEFAULT_MEASURED_SECONDS = 40

@Serializable
enum class PresentMode { FIFO, MAILBOX }

/** Classic render passes, or vkCmdBeginRendering. */
@Serializable
enum class RenderApi { RENDER_PASS, DYNAMIC_RENDERING }

/**
 * A set per material, bound per draw (the plain frame); set 0 pushed per draw; or a set allocated,
 * written and bound per draw.
 */
@Serializable
enum class Descriptors { MATERIAL_SETS, PUSH, SETS_PER_DRAW }

/** Vertex input built into each pipeline, or set per draw with vkCmdSetVertexInputEXT. */
@Serializable
enum class VertexInput { BAKED, DYNAMIC }

/**
 * A fence per frame; one timeline semaphore every submit signals; or that timeline, signalled
 * from the host when a probe finds the driver's zero-timeout status queries wait for the GPU.
 */
@Serializable
enum class Sync { FENCE, TIMELINE, TIMELINE_PROBED }

/** The plain frame's small shaders, or big ones shaped like a shader translator's output. */
@Serializable
enum class ShaderShape { PLAIN, TRANSLATED }

/** How one frame of the scene is cut up and shown. Later, profiles fill these in per player. */
@Serializable
data class WorkDescription(
    val width: Int = DEFAULT_WIDTH,
    val height: Int = DEFAULT_HEIGHT,
    val targetFps: Int = DEFAULT_FPS,
    val presentMode: PresentMode = PresentMode.FIFO,
    val swapchainImages: Int = DEFAULT_IMAGES,
    val framesInFlight: Int = DEFAULT_FRAMES_IN_FLIGHT,
    /** Meshes are split into draws of at most this many triangles. */
    val trianglesPerDraw: Int = DEFAULT_DRAW_TRIANGLES,
    /** The geometry is drawn across this many render passes. */
    val geometryPasses: Int = DEFAULT_PASSES,
    /** Material pipelines along the camera path. */
    val pipelines: Int = DEFAULT_PIPELINES,
    /** Material pipelines in use from the start; the rest first appear while the first pass is measured. */
    val basePipelines: Int = DEFAULT_BASE_PIPELINES,
    /** The fragment shader's loop count, standing in for its size. */
    val shaderSteps: Int = DEFAULT_SHADER_STEPS,
    val uniformBytesPerDraw: Int = DEFAULT_UNIFORM_BYTES,
    val submitsPerFrame: Int = DEFAULT_SUBMITS,
    val renderApi: RenderApi = RenderApi.RENDER_PASS,
    /** Every attachment loaded (cleared on its first use in a frame) and stored, in the GENERAL layout. */
    val generalLayouts: Boolean = false,
    /** Quarter-resolution full-screen passes after bloom. */
    val postPasses: Int = 0,
    /** Full memory barriers a frame, spread over the boundaries between passes. */
    val barriersPerFrame: Int = 0,
    val descriptors: Descriptors = Descriptors.MATERIAL_SETS,
    /** Every descriptor push or update behind one lock. */
    val descriptorLock: Boolean = false,
    /** Slots in one update-after-bind texture set, or 0 for a set per material. */
    val bindlessTextureSlots: Int = 0,
    /** Cull, depth, stencil, topology and the rest set per draw with Vulkan 1.3's dynamic state. */
    val dynamicState: Boolean = false,
    /** Dynamic state set only when it changed since the last draw. */
    val dynamicStateFilter: Boolean = true,
    val vertexInput: VertexInput = VertexInput.BAKED,
    /** Distinct vertex input layouts across the draws. */
    val vertexLayouts: Int = 1,
    /** The depth and stencil state set again at the start of every pass. */
    val resetDepthStencilPerPass: Boolean = false,
    /** Each geometry pass draws its geometry depth-only before the G-buffer draws. */
    val depthPrepass: Boolean = false,
    /** Depth-only draws write every colour channel through blend ZERO, ONE instead of a zero write mask. */
    val depthOnlyBlend: Boolean = false,
    /** Pipelines fast-linked from stage libraries, then replaced by an optimised link made in the background. */
    val pipelineLibraries: Boolean = false,
    /** Threads making missing pipelines while their draws are skipped; 0 makes a draw wait for its pipeline. */
    val backgroundCompileThreads: Int = 0,
    /** Pipeline compiles at once at most. */
    val compileSlots: Int = DEFAULT_COMPILE_SLOTS,
    /** Threads making the base pipelines at the start of a visit. */
    val prewarmThreads: Int = 0,
    val occlusionQueriesPerFrame: Int = 0,
    val sync: Sync = Sync.FENCE,
    /** The vkCmd* calls made on a thread of their own while the frame's thread prepares the next draws. */
    val recordingThread: Boolean = false,
    /** The frame drawn into an image of its own, then copied to the window by a present thread. */
    val presentCopy: Boolean = false,
    /** Whether that present thread waits for the frame on the CPU when the timeline is signalled from the host. */
    val presentWaitsWithHostTimeline: Boolean = true,
    val shaderShape: ShaderShape = ShaderShape.PLAIN,
    val shaderKilobytesMin: Int = MIN_SHADER_KILOBYTES,
    val shaderKilobytesMax: Int = DEFAULT_SHADER_KILOBYTES_MAX,
    /** Set in the visit's process before the driver loads. */
    val environment: Map<String, String> = emptyMap(),
) {
    /** The first field out of range, as "<field> must be from <min> to <max>", or the first rule broken, or null. */
    fun problem(): String? = rangeProblem() ?: slotsProblem() ?: ruleProblem() ?: environmentProblem()

    private fun rangeProblem(): String? =
        listOf(
            Triple("width", width, MIN_SIZE..MAX_SIZE),
            Triple("height", height, MIN_SIZE..MAX_SIZE),
            Triple("targetFps", targetFps, MIN_FPS..MAX_FPS),
            Triple("swapchainImages", swapchainImages, MIN_IMAGES..MAX_IMAGES),
            Triple("framesInFlight", framesInFlight, 1..MAX_FRAMES_IN_FLIGHT),
            Triple("trianglesPerDraw", trianglesPerDraw, 1..MAX_DRAW_TRIANGLES),
            Triple("geometryPasses", geometryPasses, 1..MAX_PASSES),
            Triple("pipelines", pipelines, 1..MAX_PIPELINES),
            Triple("basePipelines", basePipelines, 1..pipelines),
            Triple("shaderSteps", shaderSteps, 0..MAX_SHADER_STEPS),
            Triple("uniformBytesPerDraw", uniformBytesPerDraw, MIN_UNIFORM_BYTES..MAX_UNIFORM_BYTES),
            Triple("submitsPerFrame", submitsPerFrame, 1..MAX_SUBMITS),
            Triple("postPasses", postPasses, 0..MAX_POST_PASSES),
            Triple("barriersPerFrame", barriersPerFrame, 0..MAX_BARRIERS),
            Triple("vertexLayouts", vertexLayouts, 1..MAX_VERTEX_LAYOUTS),
            Triple("backgroundCompileThreads", backgroundCompileThreads, 0..MAX_BACKGROUND_THREADS),
            Triple("compileSlots", compileSlots, 1..MAX_COMPILE_SLOTS),
            Triple("prewarmThreads", prewarmThreads, 0..MAX_PREWARM_THREADS),
            Triple("occlusionQueriesPerFrame", occlusionQueriesPerFrame, 0..MAX_QUERIES),
            Triple("shaderKilobytesMin", shaderKilobytesMin, MIN_SHADER_KILOBYTES..MAX_SHADER_KILOBYTES),
            Triple("shaderKilobytesMax", shaderKilobytesMax, shaderKilobytesMin..MAX_SHADER_KILOBYTES),
        ).firstOrNull { (_, value, range) -> value !in range }
            ?.let { (name, _, range) -> "$name must be from ${range.first} to ${range.last}" }

    private fun slotsProblem(): String? =
        "bindlessTextureSlots must be 0 or from $MIN_BINDLESS_SLOTS to $MAX_BINDLESS_SLOTS".takeIf {
            bindlessTextureSlots != 0 && bindlessTextureSlots !in MIN_BINDLESS_SLOTS..MAX_BINDLESS_SLOTS
        }

    private fun ruleProblem(): String? =
        listOf(
            (renderApi == RenderApi.DYNAMIC_RENDERING && !generalLayouts) to
                "renderApi DYNAMIC_RENDERING needs generalLayouts",
            // The renderer draws GENERAL layouts and the post chain only with dynamic rendering.
            (generalLayouts && renderApi != RenderApi.DYNAMIC_RENDERING) to
                "generalLayouts needs renderApi DYNAMIC_RENDERING",
            (postPasses > 0 && renderApi != RenderApi.DYNAMIC_RENDERING) to
                "postPasses needs renderApi DYNAMIC_RENDERING",
            (vertexInput == VertexInput.DYNAMIC && !dynamicState) to "vertexInput DYNAMIC needs dynamicState",
            (resetDepthStencilPerPass && !dynamicState) to "resetDepthStencilPerPass needs dynamicState",
            // The plain shaders' set 0 holds a dynamic uniform buffer, which a push descriptor set can't.
            (descriptors != Descriptors.MATERIAL_SETS && shaderShape == ShaderShape.PLAIN) to
                "descriptors $descriptors needs shaderShape TRANSLATED",
            (shaderShape == ShaderShape.TRANSLATED && descriptors == Descriptors.MATERIAL_SETS) to
                "shaderShape TRANSLATED needs descriptors PUSH or SETS_PER_DRAW",
            (shaderShape == ShaderShape.TRANSLATED && bindlessTextureSlots == 0) to
                "shaderShape TRANSLATED needs bindlessTextureSlots",
            (bindlessTextureSlots != 0 && shaderShape == ShaderShape.PLAIN) to
                "bindlessTextureSlots needs shaderShape TRANSLATED",
            // Its depth test is equal, which needs the translated vertex shader's invariant position.
            (depthPrepass && shaderShape == ShaderShape.PLAIN) to "depthPrepass needs shaderShape TRANSLATED",
            // Translated shaders read the draw's texture index after its model matrix.
            (shaderShape == ShaderShape.TRANSLATED && uniformBytesPerDraw < TRANSLATED_MIN_UNIFORM_BYTES) to
                "shaderShape TRANSLATED needs uniformBytesPerDraw of $TRANSLATED_MIN_UNIFORM_BYTES or more",
        ).firstOrNull { it.first }?.second

    private fun environmentProblem(): String? =
        environment.entries.firstNotNullOfOrNull { (key, value) ->
            when {
                key !in ENVIRONMENT_KEYS -> "environment can't set $key"
                !ENVIRONMENT_VALUE.matches(value) -> "environment's $key has a character it can't take"
                else -> null
            }
        }
}

@Serializable
enum class PassKind { FIRST, STEADY }

/** Draw the scene on [driver], or on the phone's own driver when it's null. */
@Serializable
data class SceneVisit(
    val contractVersion: Int,
    val driver: PackageRef?,
    val work: WorkDescription,
    val warmUpSeconds: Int = DEFAULT_WARM_UP_SECONDS,
    val measuredSeconds: Int = DEFAULT_MEASURED_SECONDS,
)

/** What a visit reports. Times are CLOCK_MONOTONIC nanoseconds, the clock SurfaceFlinger uses. */
@Serializable
sealed interface SceneEvent {
    /** Sent first, before the driver loads, so Muninn watches the process from the start. */
    @Serializable
    @SerialName("started")
    data object Started : SceneEvent

    @Serializable
    @SerialName("loaded")
    data class Loaded(
        val properties: DriverProperties,
    ) : SceneEvent

    @Serializable
    @SerialName("warming")
    data class Warming(
        val pass: PassKind,
        val startNs: Long,
    ) : SceneEvent

    @Serializable
    @SerialName("measuring")
    data class Measuring(
        val pass: PassKind,
        val startNs: Long,
        val endNs: Long,
    ) : SceneEvent

    @Serializable
    @SerialName("passDone")
    data class PassDone(
        val pass: PassKind,
        /** Frames drawn while measuring. */
        val frames: Int,
        /** The median GPU time of the measured frames, or null when the driver gave none. */
        val gpuNsPerFrame: Long?,
        val pipelinesBuilt: Int,
    ) : SceneEvent

    @Serializable
    @SerialName("failed")
    data class Failed(
        val reason: String,
    ) : SceneEvent

    /** The visit lost the screen, so nothing is measured from it and the run stops. */
    @Serializable
    @SerialName("interrupted")
    data object Interrupted : SceneEvent

    @Serializable
    @SerialName("done")
    data object Done : SceneEvent
}

@Serializable
sealed interface PrepareState {
    @Serializable
    @SerialName("downloading")
    data class Downloading(
        val what: String,
        val bytes: Long,
        val totalBytes: Long,
    ) : PrepareState

    @Serializable
    @SerialName("ready")
    data object Ready : PrepareState

    @Serializable
    @SerialName("failed")
    data class Failed(
        val reason: String,
    ) : PrepareState
}
