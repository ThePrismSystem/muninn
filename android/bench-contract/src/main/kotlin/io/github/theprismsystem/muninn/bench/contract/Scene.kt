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
private const val DEFAULT_WARM_UP_SECONDS = 10
private const val DEFAULT_MEASURED_SECONDS = 40

@Serializable
enum class PresentMode { FIFO, MAILBOX }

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
) {
    /** The first field out of range, as "<field> must be from <min> to <max>", or null. */
    fun problem(): String? =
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
        ).firstOrNull { (_, value, range) -> value !in range }
            ?.let { (name, _, range) -> "$name must be from ${range.first} to ${range.last}" }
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
