package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import org.junit.Test
import kotlin.test.assertEquals

/** The fixture's session, built the way the app builds one. */
internal fun fixtureSubmission(): TypedSubmission =
    TypedSubmission(
        id = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10",
        deviceKey = "dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd",
        signedAt = "2026-12-11T20:15:30Z",
        thorModel = "thor-pro",
        gpu = "Adreno 740",
        androidBuild = "AYN-Thor-13-20240101",
        console = "switch",
        player = "eden-duo",
        playerVersion = "1.4.1",
        game = "alpha-quest",
        targetFps = 30.0,
        performanceMode = "High performance",
        fanSetting = "Smart",
        runs = fixtureRuns(),
    )

internal fun fixtureRuns(): List<TypedRun> =
    listOf(
        TypedRun(
            driver = CustomDriver("k11mch1", "v26.1.0"),
            order = 0,
            startTempC = 33.8,
            endTempC = 36.2,
            glitches = Glitches.NONE,
            averageFps = 27.8,
            onePercentLowFps = 20.1,
        ),
        TypedRun(
            driver = StockDriver("V@0762.10"),
            order = 1,
            startTempC = 34.6,
            endTempC = 36.9,
            glitches = Glitches.MINOR,
            averageFps = 24.3,
            onePercentLowFps = null,
        ),
    )

/** Numbers compared by value, so 30 and 30.0 match as they do in JavaScript. */
private fun normalized(element: JsonElement): JsonElement =
    when (element) {
        is JsonObject -> JsonObject(element.mapValues { (_, value) -> normalized(value) })
        is JsonArray -> JsonArray(element.map(::normalized))
        JsonNull -> JsonNull
        is JsonPrimitive -> if (element.isString) element else JsonPrimitive(element.double)
    }

class SubmissionTest {
    @Test
    fun encodesTheSharedFixture() {
        val expected = Json.parseToJsonElement(fixture("submission-typed.json"))
        val encoded = Json.parseToJsonElement(encodeSubmission(fixtureSubmission()))
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun namesDriversLikeTheSchema() {
        assertEquals("stock", driverId(StockDriver("V@0762.10")))
        assertEquals("k11mch1@v26.1.0", driverId(CustomDriver("k11mch1", "v26.1.0")))
    }
}
