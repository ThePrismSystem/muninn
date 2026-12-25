package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeviceModelTest {
    private val models = sampleCatalog().thorModels

    @Test
    fun picksTheModelWhoseMemoryIsNearest() {
        assertEquals("thor-base", detectModel("SM8550", 7_600_000_000, models)?.id)
        assertEquals("thor-pro", detectModel("SM8550", 11_400_000_000, models)?.id)
        assertEquals("thor-max", detectModel("SM8550", 15_300_000_000, models)?.id)
        assertEquals("thor-lite", detectModel("SM8250", 7_600_000_000, models)?.id)
        assertEquals("thor-max", detectModel("QCS8550", 16_000_000_000, models)?.id)
    }

    @Test
    fun findsNoModelOnAnotherChip() {
        assertNull(detectModel("ranchu", 8_000_000_000, models))
    }

    @Test
    fun makesDeviceTextPublishableAsTheLabelRuleCountsIt() {
        // The shared fixture's sent values pass the API's label rule in shared's tests.
        val cases =
            Json
                .parseToJsonElement(fixture("labels.json"))
                .jsonObject
                .getValue("cases")
                .jsonArray
        for (case in cases.map { it.jsonObject }) {
            val read = case.getValue("read").jsonPrimitive.content
            val sent = case.getValue("sent").jsonPrimitive.content
            assertEquals(sent, publishable(read), case.getValue("why").jsonPrimitive.content)
        }
    }

    @Test
    fun readsTheStockDriverVersionFromGlVersion() {
        assertEquals("V@0762.10", stockDriverVersion("OpenGL ES 3.2 V@0762.10 (GIT@abc, I1b2) (Date:01/01/24)"))
        assertEquals("OpenGL ES 3.0 SwiftShader 4.0.0.1", stockDriverVersion("OpenGL ES 3.0 SwiftShader 4.0.0.1"))
        assertEquals("OpenGL ES 3.0", stockDriverVersion("\tOpenGL ES\u200B 3.0 "))
        assertEquals("unknown", stockDriverVersion(""))
        assertEquals("unknown", stockDriverVersion(" \u200B "))
        assertEquals(100, stockDriverVersion("x".repeat(150)).length)
    }
}
