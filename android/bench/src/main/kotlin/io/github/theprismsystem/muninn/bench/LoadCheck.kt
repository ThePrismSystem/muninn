package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Reads what the native load check answered: an error, or the driver's properties. */
object LoadCheck {
    private val json = Json { ignoreUnknownKeys = true }
    private val unreadable = CheckOutcome.Fails("the load check answered with something unreadable")

    fun parse(text: String): CheckOutcome =
        try {
            val element = json.parseToJsonElement(text) as? JsonObject
            val error = (element?.get("error") as? JsonPrimitive)?.contentOrNull
            when {
                element == null -> unreadable
                error != null -> CheckOutcome.Fails(error)
                else -> CheckOutcome.Loads(json.decodeFromJsonElement(DriverProperties.serializer(), element))
            }
        } catch (_: IllegalArgumentException) {
            // SerializationException is one of these.
            unreadable
        }
}
