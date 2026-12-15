@file:OptIn(ExperimentalSerializationApi::class)

package io.github.theprismsystem.muninn.session

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator

// Mirrors submissionSchema in shared/src/runs/schema.ts; shared/fixtures/submission-typed.json and
// shared/fixtures/submission-recorded.json pin the two together.

/** Most runs in one session. */
const val MAX_RUNS = 12

/** The driver a run used: stock with the version it reports, or a custom release. */
@Serializable
@JsonClassDiscriminator("kind")
sealed interface DriverRef

@Serializable
@SerialName("stock")
data class StockDriver(
    val version: String,
) : DriverRef

@Serializable
@SerialName("custom")
data class CustomDriver(
    val source: String,
    val release: String,
) : DriverRef

/** "stock", or "<source>@<release>" for a custom driver, as the dataset names drivers. */
fun driverId(ref: DriverRef): String =
    when (ref) {
        is StockDriver -> "stock"
        is CustomDriver -> "${ref.source}@${ref.release}"
    }

/** The one question asked after each run. */
@Serializable
enum class Glitches {
    @SerialName("none")
    NONE,

    @SerialName("minor")
    MINOR,

    @SerialName("major")
    MAJOR,

    @SerialName("crashed")
    CRASHED,
}

@Serializable
data class TypedRun(
    val driver: DriverRef,
    val order: Int,
    val startTempC: Double,
    val endTempC: Double,
    val glitches: Glitches,
    val averageFps: Double,
    val onePercentLowFps: Double?,
)

/** A typed session as the app signs and sends it. */
@Serializable
data class TypedSubmission(
    val id: String,
    val deviceKey: String,
    val signedAt: String,
    val thorModel: String,
    val gpu: String,
    val androidBuild: String,
    val console: String,
    val player: String,
    val playerVersion: String,
    val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
    val runs: List<TypedRun>,
) {
    /** Custom drivers only change Vulkan, so a session is always Vulkan. */
    @EncodeDefault
    val renderer: String = "vulkan"

    @EncodeDefault
    val entry: String = "typed"
}

@Serializable
data class RecordedRun(
    val driver: DriverRef,
    val order: Int,
    val startTempC: Double,
    val endTempC: Double,
    val glitches: Glitches,
    /** Frame present times in whole nanoseconds from the start of the capture. */
    val frameTimesNs: List<Long>,
)

/** A recorded session as the app signs and sends it. */
@Serializable
data class RecordedSubmission(
    val id: String,
    val deviceKey: String,
    val signedAt: String,
    val thorModel: String,
    val gpu: String,
    val androidBuild: String,
    val console: String,
    val player: String,
    val playerVersion: String,
    val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
    val runs: List<RecordedRun>,
) {
    @EncodeDefault
    val renderer: String = "vulkan"

    @EncodeDefault
    val entry: String = "recorded"
}

private val format = Json { encodeDefaults = false }

fun encodeSubmission(submission: TypedSubmission): String =
    format.encodeToString(TypedSubmission.serializer(), submission)

fun encodeSubmission(submission: RecordedSubmission): String =
    format.encodeToString(RecordedSubmission.serializer(), submission)
