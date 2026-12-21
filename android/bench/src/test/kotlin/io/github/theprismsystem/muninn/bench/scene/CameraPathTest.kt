package io.github.theprismsystem.muninn.bench.scene

import org.junit.Test
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraPathTest {
    private val lap = 50.0
    private val steps = (0..(lap * 60).toInt()).map { it / 60.0 }

    @Test
    fun theLapStartsAtTheFirstKeyframe() =
        assertEquals(listOf(-1250f, 170f, -150f, 0f, 250f, -100f), cameraAt(0.0, lap).toList())

    @Test
    fun theLapCloses() {
        val start = cameraAt(0.0, lap)
        cameraAt(lap, lap).forEachIndexed { i, value -> assertEquals(start[i], value, 1e-3f) }
    }

    @Test
    fun posesAreContinuous() {
        steps.zipWithNext().forEach { (a, b) ->
            val from = cameraAt(a, lap)
            val to = cameraAt(b, lap)
            val distance = sqrt((0..2).sumOf { ((to[it] - from[it]) * (to[it] - from[it])).toDouble() })
            assertTrue(distance < 30, "the eye jumped $distance between $a s and $b s")
        }
    }

    @Test
    fun theEyeStaysInsideSponza() {
        steps.forEach { t ->
            val eye = cameraAt(t, lap)
            assertTrue(
                eye[0] in -1900f..1800f && eye[1] in -100f..1400f && eye[2] in -1150f..1100f,
                "at $t s: ${eye.toList()}",
            )
        }
    }

    @Test
    fun theTargetIsntTheEye() {
        steps.forEach { t ->
            val pose = cameraAt(t, lap)
            assertTrue((0..2).any { pose[it] != pose[it + 3] }, "at $t s")
        }
    }
}
