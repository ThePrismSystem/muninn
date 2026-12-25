@file:OptIn(ExperimentalSerializationApi::class)

package io.github.theprismsystem.muninn.session

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator

// Mirrors submissionSchema in shared/src/runs/schema.ts; the submission files in shared/fixtures
// pin the two together.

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

/** One driver's run in a session: typed in from the player's overlay, or recorded. */
@Serializable(with = RunSerializer::class)
sealed interface Run {
    val driver: DriverRef
    val order: Int
    val startTempC: Double
    val endTempC: Double
    val glitches: Glitches
}

@Serializable
data class TypedRun(
    override val driver: DriverRef,
    override val order: Int,
    override val startTempC: Double,
    override val endTempC: Double,
    override val glitches: Glitches,
    val averageFps: Double,
    val onePercentLowFps: Double?,
) : Run

/** A finished session as the outbox keeps it, stamped with the device key and time when sent. */
@Serializable(with = SubmissionSerializer::class)
sealed interface Submission {
    val id: String
    val player: String
    val game: String

    /** Set only when [player] is "other". */
    val app: RequestedApp?

    fun stamped(
        deviceKey: String,
        signedAt: String,
    ): Submission

    /** The same session under another id, as when the server lost the first. */
    fun withId(id: String): Submission
}

/** A typed session as the app signs and sends it. */
@Serializable
data class TypedSubmission(
    override val id: String,
    val deviceKey: String,
    val signedAt: String,
    val thorModel: String,
    val gpu: String,
    val androidBuild: String,
    val console: String,
    override val player: String,
    val playerVersion: String,
    override val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
    val runs: List<TypedRun>,
    val fanSpeedPercent: Int? = null,
    val clocks: ClockCaps? = null,
    override val app: RequestedApp? = null,
) : Submission {
    /** Custom drivers only change Vulkan, so a session is always Vulkan. */
    @EncodeDefault
    val renderer: String = "vulkan"

    @EncodeDefault
    val entry: String = "typed"

    override fun stamped(
        deviceKey: String,
        signedAt: String,
    ) = copy(deviceKey = deviceKey, signedAt = signedAt)

    override fun withId(id: String) = copy(id = id)
}

@Serializable
data class RecordedRun(
    override val driver: DriverRef,
    override val order: Int,
    override val startTempC: Double,
    override val endTempC: Double,
    override val glitches: Glitches,
    /** Frame present times in whole nanoseconds from the start of the capture. */
    val frameTimesNs: List<Long>,
) : Run

/** A recorded session as the app signs and sends it. */
@Serializable
data class RecordedSubmission(
    override val id: String,
    val deviceKey: String,
    val signedAt: String,
    val thorModel: String,
    val gpu: String,
    val androidBuild: String,
    val console: String,
    override val player: String,
    val playerVersion: String,
    override val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
    val runs: List<RecordedRun>,
    val fanSpeedPercent: Int? = null,
    val clocks: ClockCaps? = null,
    override val app: RequestedApp? = null,
) : Submission {
    @EncodeDefault
    val renderer: String = "vulkan"

    @EncodeDefault
    val entry: String = "recorded"

    override fun stamped(
        deviceKey: String,
        signedAt: String,
    ) = copy(deviceKey = deviceKey, signedAt = signedAt)

    override fun withId(id: String) = copy(id = id)
}

private val format = Json { encodeDefaults = false }

fun encodeSubmission(submission: Submission): String =
    when (submission) {
        is TypedSubmission -> format.encodeToString(TypedSubmission.serializer(), submission)
        is RecordedSubmission -> format.encodeToString(RecordedSubmission.serializer(), submission)
    }
