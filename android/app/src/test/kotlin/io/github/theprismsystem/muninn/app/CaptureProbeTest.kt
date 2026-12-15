package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.FakeGame
import io.github.theprismsystem.muninn.capture.FakeLayer
import io.github.theprismsystem.muninn.capture.FrameCapture
import io.github.theprismsystem.muninn.capture.ShizukuStatus
import io.github.theprismsystem.muninn.device.AppReport
import io.github.theprismsystem.muninn.results.sample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val NS_PER_MS = 1_000_000L
private const val EDEN = "SurfaceView[org.example.edenduo/org.example.edenduo.Main](BLAST)#12"
private const val AZAHAR = "SurfaceView[org.example.azahar/org.example.azahar.Main](BLAST)#30"
private val edenDuo = AppReport("Eden Duo", "org.example.edenduo", "1.4.1")
private val azahar = AppReport("Azahar", "org.example.azahar", "2125")

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.clock(): () -> Long = { testScheduler.currentTime * NS_PER_MS }

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureProbeTest {
    private fun TestScope.game(
        vararg layers: FakeLayer,
        failOnCall: Int? = null,
    ) = FakeGame(clock(), layers.toList(), failOnCall)

    @Test
    fun probesOnlyInstalledPlayersWhenReady() =
        runTest {
            val game = game(FakeLayer(EDEN, fps = 60.0), FakeLayer(AZAHAR, fps = 60.0))
            delay(2_000)
            val probe =
                probeCapture(ShizukuStatus.READY, FrameCapture(game, clock()), sample.catalog, listOf(edenDuo), null)
            val player = probe.players.single()
            assertEquals("Eden Duo", player.name)
            assertEquals(EDEN, player.layer)
            assertEquals(60.0, assertNotNull(player.averageFps), 0.5)
            assertEquals(0, player.gaps)
            assertEquals(false, probe.lost)
        }

    @Test
    fun skipsTheShellUnlessShizukuIsReady() =
        runTest {
            val game = game(FakeLayer(EDEN, fps = 60.0))
            val probe =
                probeCapture(
                    ShizukuStatus.NOT_RUNNING,
                    FrameCapture(game, clock()),
                    sample.catalog,
                    listOf(edenDuo),
                    null,
                )
            assertEquals(CaptureProbe(ShizukuStatus.NOT_RUNNING, emptyList()), probe)
            assertTrue(game.calls.isEmpty())
        }

    @Test
    fun saysWhenAnInstalledPlayerIsNotDrawing() =
        runTest {
            val probe =
                probeCapture(ShizukuStatus.READY, FrameCapture(game(), clock()), sample.catalog, listOf(edenDuo), null)
            assertEquals(listOf(PlayerProbe("Eden Duo", layer = null, averageFps = null)), probe.players)
        }

    @Test
    fun saysWhenShizukuStopsWhileFindingALayer() =
        runTest {
            val game = game(FakeLayer(EDEN, fps = 60.0), failOnCall = 1)
            val probe =
                probeCapture(ShizukuStatus.READY, FrameCapture(game, clock()), sample.catalog, listOf(edenDuo), null)
            assertEquals(CaptureProbe(ShizukuStatus.READY, emptyList(), lost = true), probe)
        }

    @Test
    fun keepsWhatItProbedWhenShizukuStopsWhileRecording() =
        runTest {
            // Eden Duo takes 11 calls: the list, one latency to find its layer and nine polls over
            // two seconds. Azahar's list and latency come next, then its first poll; the second fails.
            val game = game(FakeLayer(EDEN, fps = 60.0), FakeLayer(AZAHAR, fps = 30.0), failOnCall = 15)
            delay(2_000)
            val probe =
                probeCapture(
                    ShizukuStatus.READY,
                    FrameCapture(game, clock()),
                    sample.catalog,
                    listOf(edenDuo, azahar),
                    null,
                )
            assertEquals(true, probe.lost)
            assertEquals(listOf("Eden Duo"), probe.players.map { it.name })
        }

    @Test
    fun probesTheExtraPackageToo() =
        runTest {
            val camera = "com.android.camera2/com.android.camera.CameraActivity#120"
            val game = game(FakeLayer(camera, fps = 30.0))
            delay(2_000)
            val probe =
                probeCapture(
                    ShizukuStatus.READY,
                    FrameCapture(game, clock()),
                    sample.catalog,
                    emptyList(),
                    "com.android.camera2",
                )
            val player = probe.players.single()
            assertEquals("com.android.camera2", player.name)
            assertEquals(camera, player.layer)
            assertEquals(30.0, assertNotNull(player.averageFps), 0.5)
        }
}
