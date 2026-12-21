package io.github.theprismsystem.muninn.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import java.time.Instant
import java.time.format.DateTimeParseException

/** Reads a top run this version can't read, or one with a time no screen could show, as none. */
object KnownTopRun : KSerializer<TopRun?> {
    private val entry = TopRun.serializer().nullable

    override val descriptor: SerialDescriptor = entry.descriptor

    override fun serialize(
        encoder: Encoder,
        value: TopRun?,
    ) = entry.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): TopRun? {
        val input = decoder as? JsonDecoder ?: return entry.deserialize(decoder)
        val element = input.decodeJsonElement()
        return try {
            input.json.decodeFromJsonElement(entry, element)?.also { Instant.parse(it.submittedAt) }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
