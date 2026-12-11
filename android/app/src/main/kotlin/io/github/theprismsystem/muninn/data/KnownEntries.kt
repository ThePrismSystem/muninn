package io.github.theprismsystem.muninn.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

/**
 * Reads a list one entry at a time and leaves out any entry this version can't read, such as a
 * result for a GPU group or a recommendation added after it, so the rest still show. New values
 * like these don't change the format version; a new shape does.
 */
open class KnownEntries<T>(
    private val entry: KSerializer<T>,
) : KSerializer<List<T>> {
    private val list = ListSerializer(entry)

    override val descriptor: SerialDescriptor = list.descriptor

    override fun serialize(
        encoder: Encoder,
        value: List<T>,
    ) = list.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<T> {
        val input = decoder as? JsonDecoder ?: return list.deserialize(decoder)
        val entries = input.decodeJsonElement() as? JsonArray ?: throw SerializationException("Expected a list.")
        return entries.mapNotNull {
            try {
                input.json.decodeFromJsonElement(entry, it)
            } catch (_: IllegalArgumentException) {
                // SerializationException is one: the entry carries a value this version doesn't know.
                null
            }
        }
    }
}

object KnownResults : KnownEntries<PlayerResult>(PlayerResult.serializer())

object KnownThorModels : KnownEntries<ThorModel>(ThorModel.serializer())
