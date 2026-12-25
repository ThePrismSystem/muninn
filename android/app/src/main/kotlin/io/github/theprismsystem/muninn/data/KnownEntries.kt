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
 * Reads a list one entry at a time and leaves out any entry that carries a value added after this
 * version, such as a result for a new GPU group or a new kind of recommendation, so the rest still
 * show. New values like these don't change the format version; a new shape does, so an entry
 * missing a field or holding the wrong type fails the whole file as bad data.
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
            } catch (error: SerializationException) {
                if (error.isNewValue()) null else throw error
            }
        }
    }
}

/** kotlinx.serialization's words for an enum value or a subtype this version doesn't know. */
private val NEW_VALUE_MESSAGES = listOf("does not contain element with name", "is not found in the polymorphic scope")

private fun SerializationException.isNewValue() = NEW_VALUE_MESSAGES.any { it in message.orEmpty() }

object KnownResults : KnownEntries<PlayerResult>(PlayerResult.serializer())

object KnownThorModels : KnownEntries<ThorModel>(ThorModel.serializer())
