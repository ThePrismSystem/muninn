package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val TOLERANCE = 1e-9

class MetricsTest {
    @Test
    fun matchesTheSharedFixture() {
        val fixture = Json.parseToJsonElement(fixture("recorded-metrics.json")).jsonObject
        val expected = fixture.getValue("metrics").jsonObject
        val metrics: RecordedMetrics =
            assertNotNull(
                recordedMetrics(
                    fixture.getValue("frameTimesNs").jsonArray.map { it.jsonPrimitive.long },
                    fixture.getValue("targetFps").jsonPrimitive.double,
                ),
            )
        assertEquals(expected.getValue("averageFps").jsonPrimitive.double, metrics.averageFps, TOLERANCE)
        assertEquals(expected.getValue("onePercentLowFps").jsonPrimitive.double, metrics.onePercentLowFps, TOLERANCE)
        assertEquals(expected.getValue("durationS").jsonPrimitive.double, metrics.durationS, TOLERANCE)
        assertEquals(expected.getValue("stutters").jsonPrimitive.int, metrics.stutters)
        assertEquals(1, metrics.stutters)
    }

    @Test
    fun isNullWithFewerThanTwoDistinctTimes() {
        assertNull(recordedMetrics(emptyList(), 60.0))
        assertNull(recordedMetrics(listOf(5L, 5L), 60.0))
    }

    @Test
    fun skipsATimeThatGoesBackwardsAndMeasuresTheNextFrameFromIt() {
        val metrics = assertNotNull(recordedMetrics(listOf(0L, 10_000_000L, 5_000_000L, 20_000_000L), 60.0))
        assertEquals(0.025, metrics.durationS, TOLERANCE)
        assertEquals(80.0, metrics.averageFps, TOLERANCE)
    }

    @Test
    fun countsAStutterWhenAFrameTakesTwiceTheTargetInterval() {
        val frames = listOf(0L, 16_666_667L, 56_666_667L)
        assertEquals(1, recordedMetrics(frames, 60.0)?.stutters)
        assertEquals(0, recordedMetrics(frames, 30.0)?.stutters)
    }
}
