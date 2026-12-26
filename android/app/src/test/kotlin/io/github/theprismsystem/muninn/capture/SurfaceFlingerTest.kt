package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.data.fixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val NS_PER_SECOND = 1_000_000_000L

/** A latency whose presents are spread evenly over the second up to [endNs]. */
private fun drawing(
    frames: Int,
    endNs: Long,
): Latency =
    Latency(
        refreshPeriodNs = 16_666_666,
        presentsNs = (frames - 1 downTo 0).map { endNs - it * (NS_PER_SECOND / frames) },
        full = false,
    )

class SurfaceFlingerTest {
    @Test
    fun readsAPlayersFrames() {
        val latency = assertNotNull(parseLatency(fixture("surfaceflinger/latency-camera.txt")))
        assertEquals(16_666_666, latency.refreshPeriodNs)
        assertEquals(127, latency.presentsNs.size)
        assertEquals(latency.presentsNs.sorted(), latency.presentsNs)
        assertEquals(156_724_671_824, latency.presentsNs.first())
        assertEquals(true, latency.full)
    }

    @Test
    fun readsAnEmptyLayer() {
        for (dump in listOf(fixture("surfaceflinger/latency-container.txt"), "16666666\n")) {
            val latency = assertNotNull(parseLatency(dump))
            assertEquals(emptyList(), latency.presentsNs)
            assertEquals(false, latency.full)
        }
    }

    @Test
    fun skipsFramesNotPresentedYet() {
        val dump = "16666666\n1\t0\t1\n2\t9223372036854775807\t2\n3\t30\t3\n4\t40"
        assertEquals(listOf(30L), parseLatency(dump)?.presentsNs)
    }

    @Test
    fun rejectsOutputThatIsntALatencyDump() {
        assertNull(parseLatency(""))
        assertNull(parseLatency("Permission Denial"))
    }

    @Test
    fun findsThePlayersLayers() {
        assertEquals(
            listOf(
                "d7d6818 com.android.camera2/com.android.camera.CameraActivity#113",
                "com.android.camera2/com.android.camera.CameraActivity#120",
            ),
            candidateLayers(fixture("surfaceflinger/list.txt"), listOf("com.android.camera2")),
        )
    }

    @Test
    fun leavesOutLayersThatNeverHoldTheGamesFrames() {
        val list =
            listOf(
                "ActivityRecord{1 u0 dev.example/.Main}#1",
                "2 ActivityRecordInputSink dev.example/.Main#2",
                "Background for SurfaceView[dev.example/.Main]#3",
                "Bounds for - dev.example/.Main#4",
                "Surface(name=dev.example/.Main)/@0x1 - animation-leash of app_transition#5",
                "SurfaceView[dev.example/.Main](BLAST)#6",
                "dev.example.other/.Main#7",
                "my.dev.example/.Main#8",
            ).joinToString("\n")
        assertEquals(listOf("SurfaceView[dev.example/.Main](BLAST)#6"), candidateLayers(list, listOf("dev.example")))
    }

    @Test
    fun leavesOutLayersTheShellServiceWouldRefuse() {
        val list = "SurfaceView[dev.example/.Main]\tx#6\nSurfaceView[dev.example/.Main](BLAST)#7\n"
        assertEquals(listOf("SurfaceView[dev.example/.Main](BLAST)#7"), candidateLayers(list, listOf("dev.example")))
    }

    @Test
    fun picksTheLayerThatDrewMostInTheLastSecond() {
        val now = 10 * NS_PER_SECOND
        val polls = mapOf("idle" to LayerPoll(drawing(10, now), now), "busy" to LayerPoll(drawing(120, now), now))
        assertEquals("busy", busiestLayer(polls))
        val stale = Latency(16_666_666, (0L until 127L).map { now - 5 * NS_PER_SECOND - it }.sorted(), full = true)
        assertEquals(
            "live",
            busiestLayer(
                mapOf(
                    "stale" to LayerPoll(stale, now),
                    "live" to LayerPoll(drawing(10, now), now),
                ),
            ),
        )
    }

    @Test
    fun countsEachLayerOverTheSecondBeforeItsOwnPoll() {
        // The shell took two seconds to answer between the two polls.
        val first = 10 * NS_PER_SECOND
        val second = first + 2 * NS_PER_SECOND
        val polls =
            mapOf(
                "game" to LayerPoll(drawing(120, first), first),
                "menu" to LayerPoll(drawing(30, second), second),
            )
        assertEquals("game", busiestLayer(polls))
    }

    @Test
    fun picksNoLayerWhenNoneDrewInTheLastSecond() {
        val now = 10 * NS_PER_SECOND
        assertNull(busiestLayer(mapOf("old" to LayerPoll(drawing(60, now - 2 * NS_PER_SECOND), now))))
        assertNull(busiestLayer(mapOf("empty" to LayerPoll(Latency(16_666_666, emptyList(), full = false), now))))
        assertNull(busiestLayer(emptyMap()))
    }
}
