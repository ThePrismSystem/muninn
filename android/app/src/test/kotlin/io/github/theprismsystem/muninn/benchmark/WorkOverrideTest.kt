package io.github.theprismsystem.muninn.benchmark

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class WorkOverrideTest {
    @Test
    fun noTextIsNoOverride() {
        assertNull(readWorkOverride(null))
        assertNull(readWorkOverride(" \n"))
    }

    @Test
    fun anObjectIsTheOverride() =
        assertEquals(buildJsonObject { put("postPasses", JsonPrimitive(5)) }, readWorkOverride("""{"postPasses":5}"""))

    @Test
    fun anArrayIsAnError() {
        val error = assertFailsWith<WorkOverrideError> { readWorkOverride("[1]") }
        assertEquals("isn't a JSON object", error.message)
    }

    @Test
    fun brokenJsonIsAnError() {
        assertFailsWith<WorkOverrideError> { readWorkOverride("{") }
    }
}
