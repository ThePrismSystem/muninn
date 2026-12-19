package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.capture.GPU_CLOCK_FILE
import io.github.theprismsystem.muninn.capture.GPU_TEMP_FILE
import io.github.theprismsystem.muninn.capture.GPU_THERMAL_FILE
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.readFileCommand
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GpuSamplesTest {
    @Test
    fun readsTheThorsFiles() {
        assertEquals(GpuSample(615_000_000, 42.8, 0), parseGpuSample("615000000\n", "42800\n", "0\n"))
    }

    @Test
    fun junkIsNull() {
        assertEquals(GpuSample(null, null, null), parseGpuSample("cat: denied", null, "x"))
    }

    @Test
    fun throttledNeedsALevelAboveZero() {
        assertEquals(false, watch(listOf(GpuSample(615_000_000, 40.0, 0))).throttled)
        assertEquals(true, watch(listOf(GpuSample(615_000_000, 40.0, 0), GpuSample(475_000_000, 51.0, 2))).throttled)
        assertNull(watch(listOf(GpuSample(615_000_000, 40.0, null))).throttled)
        assertNull(watch(emptyList()).throttled)
    }

    @Test
    fun watchKeepsTheClockRange() {
        val samples =
            listOf(
                GpuSample(615_000_000, 42.8, 0),
                GpuSample(680_000_000, 47.1, 1),
                GpuSample(null, null, null),
            )
        assertEquals(GpuWatch(615_000_000, 680_000_000, 1, 47.1), watch(samples))
    }

    @Test
    fun theSamplerReadsTheThreeFiles() =
        runTest {
            val files =
                mapOf(
                    readFileCommand(GPU_CLOCK_FILE) to "680000000\n",
                    readFileCommand(GPU_TEMP_FILE) to "39500\n",
                    readFileCommand(GPU_THERMAL_FILE) to "cat: $GPU_THERMAL_FILE: Permission denied\n",
                )
            val shell = Shell { args -> files.getValue(args) }
            assertEquals(GpuSample(680_000_000, 39.5, null), GpuSampler(shell).sample())
        }

    @Test
    fun aLostShellGivesNothing() =
        runTest {
            val shell = Shell { throw ShellUnavailable() }
            assertEquals(GpuSample(null, null, null), GpuSampler(shell).sample())
        }
}
