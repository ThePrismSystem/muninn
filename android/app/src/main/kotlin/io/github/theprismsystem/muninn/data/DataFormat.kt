package io.github.theprismsystem.muninn.data

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.format.DateTimeParseException

/** The published data is newer than this app can read. */
class NewerFormatException(
    val version: Int,
) : Exception("The data is in format $version; this app reads up to ${DataFormat.SUPPORTED_FORMAT_VERSION}.")

/** The published data didn't parse: cut off, or not the shape the schema writes. */
class BadDataException(
    cause: Throwable,
) : Exception("The data didn't parse.", cause)

object DataFormat {
    const val SUPPORTED_FORMAT_VERSION = 1

    // Fields added to the dataset later don't stop an older app reading it, and an enum value
    // added later reads as the property's default.
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            classDiscriminator = "kind"
        }

    fun parseDataset(text: String): Dataset {
        val element = parse(text)
        // Read before the full decode, so a newer format with a new shape still says so.
        val version = ((element as? JsonObject)?.get("formatVersion") as? JsonPrimitive)?.intOrNull
        if (version != null && version > SUPPORTED_FORMAT_VERSION) {
            throw NewerFormatException(version)
        }
        val dataset = decode(Dataset.serializer(), element)
        // Checked here, so a timestamp the screens can't read is bad data, not a crash while drawing.
        try {
            Instant.parse(dataset.generatedAt)
        } catch (error: DateTimeParseException) {
            throw BadDataException(error)
        }
        return dataset
    }

    fun parseCatalog(text: String): Catalog = decode(Catalog.serializer(), parse(text))

    private fun parse(text: String): JsonElement =
        try {
            json.parseToJsonElement(text)
        } catch (error: SerializationException) {
            throw BadDataException(error)
        }

    private fun <T> decode(
        strategy: DeserializationStrategy<T>,
        element: JsonElement,
    ): T =
        try {
            json.decodeFromJsonElement(strategy, element)
        } catch (error: IllegalArgumentException) {
            // SerializationException, and so every missing-field or wrong-type error, is one.
            throw BadDataException(error)
        }
}
