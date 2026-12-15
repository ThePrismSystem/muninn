package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShellCommandTest {
    @Test
    fun allowsListingLayers() {
        assertTrue(allowedCommand(listOf("dumpsys", "SurfaceFlinger", "--list")))
    }

    @Test
    fun allowsOneLayersLatency() {
        val layer = "d7d6818 com.example/com.example.Main#113"
        assertTrue(allowedCommand(listOf("dumpsys", "SurfaceFlinger", "--latency", layer)))
    }

    @Test
    fun refusesEverythingElse() {
        val refused =
            listOf(
                emptyList(),
                listOf("sh", "-c", "id"),
                listOf("dumpsys", "SurfaceFlinger"),
                listOf("dumpsys", "SurfaceFlinger", "--latency"),
                listOf("dumpsys", "SurfaceFlinger", "--latency", ""),
                listOf("dumpsys", "SurfaceFlinger", "--latency", "a\nb"),
                listOf("dumpsys", "SurfaceFlinger", "--latency", "a", "b"),
                listOf("dumpsys", "SurfaceFlinger", "--list", "--latency"),
                listOf("dumpsys", "activity"),
            )
        for (args in refused) assertFalse(allowedCommand(args), "allowed $args")
    }
}
