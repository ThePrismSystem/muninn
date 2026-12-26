package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BoundedRunTest {
    @Test
    fun returnsACommandsOutput() {
        assertEquals("muninn\n", runBounded(listOf("echo", "muninn"), timeoutMs = 5_000, maxBytes = 1024))
    }

    @Test
    fun keepsOnlyTheFirstBytesOfALongOutput() {
        assertEquals("y\ny\ny", runBounded(listOf("yes"), timeoutMs = 5_000, maxBytes = 5))
    }

    @Test
    fun endsACommandThatWritesNothingPastItsTime() {
        val started = System.nanoTime()
        val error =
            assertFailsWith<IllegalStateException> {
                runBounded(listOf("sleep", "30"), timeoutMs = 200, maxBytes = 1024)
            }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 10_000)
        assertEquals("sleep ran past 200 ms", error.message)
    }
}
