package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The file debug builds read from Muninn's external files folder to change every visit's work. */
const val WORK_OVERRIDE_FILE = "bench-work.json"

class WorkOverrideError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

// Strict, so a misspelt field is an error rather than nothing.
private val strict = Json

/** The override in [text], or null when there's none. */
fun readWorkOverride(text: String?): JsonObject? {
    if (text.isNullOrBlank()) return null
    val element =
        try {
            strict.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw WorkOverrideError(e.message ?: "isn't JSON", e)
        }
    return element as? JsonObject ?: throw WorkOverrideError("isn't a JSON object")
}

/** [work] with the override's fields in place of its own. */
internal fun overridden(
    work: WorkDescription,
    override: JsonObject,
): WorkDescription {
    val fields = strict.encodeToJsonElement(WorkDescription.serializer(), work).jsonObject
    return try {
        strict.decodeFromJsonElement(WorkDescription.serializer(), JsonObject(fields + override))
    } catch (e: IllegalArgumentException) {
        throw WorkOverrideError(e.message ?: "doesn't describe a work", e)
    }
}
