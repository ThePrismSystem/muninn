package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals

class AynSettingsTest {
    private val fixture = Json.parseToJsonElement(fixture("ayn-settings.json")).jsonObject

    private fun codes(key: String): Map<String, String> =
        fixture.getValue(key).jsonObject.mapValues { it.value.jsonPrimitive.content }

    @Test
    fun matchesTheNamesSharedPublishes() {
        assertEquals(codes("performanceModes").toList(), PERFORMANCE_CODES.toList())
        assertEquals(codes("fanSettings").toList(), FAN_CODES.toList())
        assertEquals(fixture.getValue("customFan").jsonPrimitive.content, CUSTOM_FAN)
        assertEquals(PERFORMANCE_CODES.values.toList(), PERFORMANCE_MODES)
        assertEquals(FAN_CODES.values.toList(), FAN_SETTINGS)
    }
}
