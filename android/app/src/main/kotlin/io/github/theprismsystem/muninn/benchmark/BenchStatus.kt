package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchJson
import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Where Muninn stands with Muninn Bench. */
sealed interface BenchStatus {
    data object NotInstalled : BenchStatus

    data object Connecting : BenchStatus

    data class Connected(
        val report: BenchReport,
    ) : BenchStatus

    data class Failed(
        val reason: String,
    ) : BenchStatus
}

private val unreadable = BenchStatus.Failed("Muninn Bench sent a report this Muninn can't read")

/**
 * Reads a report from Muninn Bench. The contract version is read before the rest, so a report
 * from a newer Muninn Bench, in a shape this Muninn can't read, still says which app to update.
 */
fun statusOf(reportJson: String): BenchStatus {
    val version =
        try {
            ((Json.parseToJsonElement(reportJson) as? JsonObject)?.get("contractVersion") as? JsonPrimitive)?.intOrNull
        } catch (_: IllegalArgumentException) {
            // SerializationException is one of these.
            null
        }
    return when {
        version == null -> unreadable
        version > CONTRACT_VERSION -> BenchStatus.Failed("Muninn Bench is newer than this Muninn: update Muninn")
        version < CONTRACT_VERSION -> BenchStatus.Failed("Muninn Bench is older than this Muninn: update Muninn Bench")
        else -> decode(reportJson)
    }
}

private fun decode(reportJson: String): BenchStatus =
    try {
        BenchStatus.Connected(BenchJson.decodeReport(reportJson))
    } catch (_: IllegalArgumentException) {
        unreadable
    }
