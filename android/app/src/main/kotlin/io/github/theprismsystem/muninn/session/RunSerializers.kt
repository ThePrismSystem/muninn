package io.github.theprismsystem.muninn.session

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Runs and submissions carry no class name in their JSON: the API's schema has none, and the
// files Muninn wrote before recorded sessions have none either. These pick the class from the
// fields instead, and write each class as its own serializer does.

private fun Decoder.json(): JsonDecoder = this as? JsonDecoder ?: throw SerializationException("Only JSON is read")

/** A run with frame times was recorded; any other was typed. */
object RunSerializer : KSerializer<Run> {
    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("io.github.theprismsystem.muninn.session.Run")

    override fun serialize(
        encoder: Encoder,
        value: Run,
    ) = when (value) {
        is TypedRun -> encoder.encodeSerializableValue(TypedRun.serializer(), value)
        is RecordedRun -> encoder.encodeSerializableValue(RecordedRun.serializer(), value)
    }

    override fun deserialize(decoder: Decoder): Run {
        val json = decoder.json()
        val element = json.decodeJsonElement()
        return if ("frameTimesNs" in element.jsonObject) {
            json.json.decodeFromJsonElement(RecordedRun.serializer(), element)
        } else {
            json.json.decodeFromJsonElement(TypedRun.serializer(), element)
        }
    }
}

/** A submission whose `entry` is "recorded" was recorded; any other, or none, was typed. */
object SubmissionSerializer : KSerializer<Submission> {
    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("io.github.theprismsystem.muninn.session.Submission")

    override fun serialize(
        encoder: Encoder,
        value: Submission,
    ) = when (value) {
        is TypedSubmission -> encoder.encodeSerializableValue(TypedSubmission.serializer(), value)
        is RecordedSubmission -> encoder.encodeSerializableValue(RecordedSubmission.serializer(), value)
    }

    override fun deserialize(decoder: Decoder): Submission {
        val json = decoder.json()
        val element = json.decodeJsonElement()
        return if (element.jsonObject["entry"]?.jsonPrimitive?.content == "recorded") {
            json.json.decodeFromJsonElement(RecordedSubmission.serializer(), element)
        } else {
            json.json.decodeFromJsonElement(TypedSubmission.serializer(), element)
        }
    }
}
