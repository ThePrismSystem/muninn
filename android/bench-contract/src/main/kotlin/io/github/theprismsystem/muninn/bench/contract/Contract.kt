package io.github.theprismsystem.muninn.bench.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// What Muninn and Muninn Bench say to each other. Muninn binds BENCH_SERVICE, which only an
// app signed with Muninn's key can reach, and each message carries one JSON document under
// KEY_JSON. Driver code runs only in Muninn Bench, so it never has Muninn's key or data.

/** Raised when a message's shape changes in a way an older app can't read. */
const val CONTRACT_VERSION = 2

const val BENCH_SERVICE = "io.github.theprismsystem.muninn.bench.BenchService"

/** Muninn to Muninn Bench: a CheckRequest. */
const val MSG_CHECK = 1

/** Muninn to Muninn Bench: send the current report. */
const val MSG_STATE = 2

/** Muninn Bench to Muninn: a BenchReport. */
const val MSG_REPORT = 3

const val KEY_JSON = "json"

/** The id of the phone's own driver in a report. */
const val STOCK_ID = "stock"

private const val MAJOR_SHIFT = 22
private const val MINOR_SHIFT = 12
private const val MINOR_MASK = 0x3ffL
private const val PATCH_MASK = 0xfffL

/** One driver zip from a GitHub release, as the catalog lists it. */
@Serializable
data class PackageRef(
    val source: String,
    val release: String,
    val name: String,
    val url: String,
    val sizeBytes: Long,
    /** GitHub's SHA-256 of the zip, when it gives one. */
    val sha256: String?,
) {
    val id: String get() = "$source/$release/$name"
}

/** What a driver said about itself when it loaded. */
@Serializable
data class DriverProperties(
    val driverId: Int,
    val driverVersion: Long,
    val driverName: String,
    val driverInfo: String,
    val apiVersion: Long,
    val vendorId: Int,
    val deviceId: Int,
    val deviceName: String,
    val extensions: List<String>,
    val features: Map<String, Boolean>,
    val limits: Map<String, Long>,
)

@Serializable
sealed interface CheckOutcome {
    @Serializable
    @SerialName("loads")
    data class Loads(
        val properties: DriverProperties,
    ) : CheckOutcome

    @Serializable
    @SerialName("fails")
    data class Fails(
        val reason: String,
    ) : CheckOutcome
}

@Serializable
enum class Phase { WAITING, DOWNLOADING, CHECKING, DONE }

/** Where one driver is in a check. The stock driver has no ref and the id STOCK_ID. */
@Serializable
data class PackageState(
    val id: String,
    val ref: PackageRef?,
    val phase: Phase,
    val downloadedBytes: Long = 0,
    val outcome: CheckOutcome? = null,
)

/** Download the packages that aren't yet, and load-check the stock driver and each package. */
@Serializable
data class CheckRequest(
    val contractVersion: Int,
    val packages: List<PackageRef>,
)

@Serializable
data class BenchReport(
    val contractVersion: Int,
    val benchVersion: String,
    val busy: Boolean,
    val packages: List<PackageState>,
)

object BenchJson {
    // A field added later doesn't stop an older app reading the rest.
    private val json =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "kind"
        }

    fun encode(request: CheckRequest): String = json.encodeToString(request)

    fun decodeRequest(text: String): CheckRequest = json.decodeFromString(text)

    fun encode(report: BenchReport): String = json.encodeToString(report)

    fun decodeReport(text: String): BenchReport = json.decodeFromString(text)

    fun encode(visit: SceneVisit): String = json.encodeToString(visit)

    fun decodeVisit(text: String): SceneVisit = json.decodeFromString(text)

    fun encode(event: SceneEvent): String = json.encodeToString(event)

    fun decodeEvent(text: String): SceneEvent = json.decodeFromString(text)

    fun encode(state: PrepareState): String = json.encodeToString(state)

    fun decodePrepare(text: String): PrepareState = json.decodeFromString(text)
}

/** A Vulkan version as major.minor.patch. Qualcomm's and Mesa's driver versions pack the same way. */
fun vulkanVersionText(version: Long): String =
    "${version shr MAJOR_SHIFT}.${(version shr MINOR_SHIFT) and MINOR_MASK}.${version and PATCH_MASK}"
