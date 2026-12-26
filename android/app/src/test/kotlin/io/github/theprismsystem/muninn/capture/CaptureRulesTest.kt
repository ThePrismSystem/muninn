package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import kotlin.test.assertEquals

/** Frame times from one case of shared/fixtures/recorded-captures.json, its runs spelled out. */
private fun frames(case: JsonObject): List<Long> =
    case.getValue("frameTimesNs").jsonArray.flatMap { piece ->
        if (piece is JsonPrimitive) {
            listOf(piece.long)
        } else {
            val run = piece.jsonObject
            val from = run.getValue("fromNs").jsonPrimitive.long
            val step = run.getValue("stepNs").jsonPrimitive.long
            List(run.getValue("count").jsonPrimitive.int) { from + it * step }
        }
    }

class CaptureRulesTest {
    @Test
    fun givesTheSharedCapturesScoringsVerdict() {
        val captures = Json.parseToJsonElement(fixture("recorded-captures.json")).jsonObject.getValue("captures")
        for (case in captures.jsonArray.map { it.jsonObject }) {
            val name = case.getValue("name").jsonPrimitive.content
            assertEquals(case.getValue("accepted").jsonPrimitive.boolean, meetsCaptureRules(frames(case)), name)
            assertEquals(meetsCaptureRules(frames(case)), RunCapture(33.8, 35.1, frames(case), 0).complete(), name)
        }
    }
}
