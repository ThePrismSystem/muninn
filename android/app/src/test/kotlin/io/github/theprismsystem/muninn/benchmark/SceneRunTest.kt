package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.capture.FrameCapture
import io.github.theprismsystem.muninn.capture.GPU_CLOCK_FILE
import io.github.theprismsystem.muninn.capture.GPU_TEMP_FILE
import io.github.theprismsystem.muninn.capture.GPU_THERMAL_FILE
import io.github.theprismsystem.muninn.capture.LIST_LAYERS
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.latencyCommand
import io.github.theprismsystem.muninn.capture.readFileCommand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NS_PER_MS = 1_000_000L
private const val NS_PER_SECOND = 1_000_000_000L
private const val FRAME_NS = 16_666_666L
private const val HISTORY = 127
private const val GAP_NS = 100_000_000L
private const val BENCH = "io.github.theprismsystem.muninn.bench.debug"
private const val LAYER = "SurfaceView[$BENCH/io.github.theprismsystem.muninn.bench.visit.VisitActivity](BLAST)#7"
private const val WARM_UP_MS = 10_000L
private const val MEASURED_MS = 40_000L
private const val CRASHED = "the driver crashed the visit"

private val PROPERTIES =
    DriverProperties(
        8,
        1,
        "Qualcomm",
        "info",
        4_206_592,
        20_803,
        1_126_400,
        "Adreno (TM) 740",
        emptyList(),
        emptyMap(),
        emptyMap(),
    )
private val VISIT = SceneVisit(CONTRACT_VERSION, null, WorkDescription())

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.now(): Long = testScheduler.currentTime * NS_PER_MS

/** A shell answering as the Thor would while the visit draws at 60 fps from time 0. */
private class FakeThor(
    private val nowNs: () -> Long,
) : Shell {
    var listed = true
    var unavailable = false
    var firstFrameNs = 0L
    var gapAtNs: Long? = null
    var thermal: (Long) -> String = { "0\n" }

    override suspend fun run(args: List<String>): String {
        if (unavailable) throw ShellUnavailable()
        return when (args) {
            LIST_LAYERS -> if (listed) "Wallpaper#3\n$LAYER\n" else "Wallpaper#3\n"
            latencyCommand(LAYER) -> latency(nowNs())
            readFileCommand(GPU_CLOCK_FILE) -> "615000000\n"
            readFileCommand(GPU_TEMP_FILE) -> "42800\n"
            readFileCommand(GPU_THERMAL_FILE) -> thermal(nowNs())
            else -> error("Not a command the run should send: $args")
        }
    }

    private fun latency(now: Long): String {
        val drawn = now / FRAME_NS
        val gap = gapAtNs
        val frames =
            ((drawn - HISTORY + 1).coerceAtLeast(1)..drawn)
                .map { it * FRAME_NS }
                .filter { it >= firstFrameNs }
                .filter { gap == null || it <= gap || it > gap + GAP_NS }
        val rows = List(HISTORY - frames.size) { "0\t0\t0" } + frames.map { "${it - 1}\t$it\t${it - 1}" }
        return "$FRAME_NS\n" + rows.joinToString("") { "$it\n" } + "\n"
    }
}

/** A Muninn Bench whose visit plays [script] on the test's clock. */
private class FakeBench(
    private val scope: TestScope,
    private val script: suspend TestScope.(SendChannel<VisitSignal>) -> Unit,
) : BenchLink {
    var prepared: PrepareState = PrepareState.Ready
    var launches = 0
    var clears = 0

    override suspend fun prepare(
        visit: SceneVisit,
        progress: (PrepareState) -> Unit,
    ): PrepareState {
        progress(PrepareState.Downloading("the scene", 1, 2))
        return prepared
    }

    override fun launch(visit: SceneVisit): ReceiveChannel<VisitSignal> {
        launches += 1
        val channel = Channel<VisitSignal>(Channel.UNLIMITED)
        scope.backgroundScope.launch { scope.script(channel) }
        return channel
    }

    override fun clear() {
        clears += 1
    }
}

private suspend fun SendChannel<VisitSignal>.event(event: SceneEvent) = send(VisitSignal.Event(event))

/** A visit as Muninn Bench plays it: the driver loads, then each pass warms up and is measured. */
private suspend fun TestScope.wholeVisit(
    channel: SendChannel<VisitSignal>,
    passes: List<PassKind> = PassKind.entries,
    done: Boolean = true,
) {
    channel.event(SceneEvent.Started)
    channel.event(SceneEvent.Loaded(PROPERTIES))
    for (pass in passes) {
        val start = now()
        channel.event(SceneEvent.Warming(pass, start))
        delay(WARM_UP_MS)
        channel.event(SceneEvent.Measuring(pass, start + WARM_UP_MS * NS_PER_MS, now() + MEASURED_MS * NS_PER_MS))
        delay(MEASURED_MS)
        channel.event(SceneEvent.PassDone(pass, 2_400, 8_000_000, 4))
    }
    if (done) channel.event(SceneEvent.Done)
}

private fun TestScope.sceneRun(
    bench: BenchLink,
    thor: FakeThor,
) = SceneRun(bench, FrameCapture(thor, { now() }), thor, { 36.5 }, BENCH)

@OptIn(ExperimentalCoroutinesApi::class)
class SceneRunTest {
    @Test
    fun aCleanVisitMeasuresBothPasses() =
        runTest {
            val stages = mutableListOf<VisitStage>()
            val measured =
                assertIs<VisitOutcome.Measured>(
                    sceneRun(FakeBench(this) { wholeVisit(it) }, FakeThor { now() }).run(VISIT) { stages += it },
                )
            assertEquals(PROPERTIES, measured.properties)
            assertEquals(60.0, assertNotNull(measured.averageFps), 0.5)
            assertEquals(0.0, measured.stuttersPerMinute)
            assertTrue(measured.first.capture.complete)
            assertTrue(measured.steady.capture.complete)
            assertEquals(SceneEvent.PassDone(PassKind.STEADY, 2_400, 8_000_000, 4), measured.steady.reported)
            assertEquals(36.5, measured.first.batteryTempC)
            assertEquals(GpuWatch(615_000_000, 615_000_000, 0, 42.8), measured.first.gpu)
            assertEquals(
                listOf(
                    VisitStage.Preparing(PrepareState.Downloading("the scene", 1, 2)),
                    VisitStage.Loading,
                    VisitStage.Warming(PassKind.FIRST),
                    VisitStage.Measuring(PassKind.FIRST),
                    VisitStage.Warming(PassKind.STEADY),
                    VisitStage.Measuring(PassKind.STEADY),
                ),
                stages,
            )
        }

    @Test
    fun aStutterInTheFirstPassCounts() =
        runTest {
            val thor = FakeThor { now() }.apply { gapAtNs = 30 * NS_PER_SECOND }
            val measured =
                assertIs<VisitOutcome.Measured>(sceneRun(FakeBench(this) { wholeVisit(it) }, thor).run(VISIT) {})
            assertEquals(1, assertNotNull(measured.first.capture.metrics).stutters)
            assertEquals(0, assertNotNull(measured.steady.capture.metrics).stutters)
            assertEquals(1.5, assertNotNull(measured.stuttersPerMinute), 0.01)
            assertEquals(60.0, assertNotNull(measured.onePercentLowFps), 0.5)
        }

    @Test
    fun aThermalLevelMarksThePassThrottled() =
        runTest {
            val thor = FakeThor { now() }.apply { thermal = { if (it < 50 * NS_PER_SECOND) "2\n" else "0\n" } }
            val measured =
                assertIs<VisitOutcome.Measured>(sceneRun(FakeBench(this) { wholeVisit(it) }, thor).run(VISIT) {})
            assertEquals(true, measured.first.gpu.throttled)
            assertEquals(false, measured.steady.gpu.throttled)
        }

    @Test
    fun anUnreadableThermalLevelIsUnknown() =
        runTest {
            val thor = FakeThor { now() }.apply { thermal = { "cat: $GPU_THERMAL_FILE: Permission denied\n" } }
            val measured =
                assertIs<VisitOutcome.Measured>(sceneRun(FakeBench(this) { wholeVisit(it) }, thor).run(VISIT) {})
            assertNull(measured.first.gpu.throttled)
            assertEquals(615_000_000, measured.first.gpu.clockMaxHz)
        }

    @Test
    fun aDeathBeforeLoadedFails() =
        runTest {
            val bench =
                FakeBench(this) {
                    it.event(SceneEvent.Started)
                    it.send(VisitSignal.Died)
                }
            assertEquals(VisitOutcome.Failed(CRASHED), sceneRun(bench, FakeThor { now() }).run(VISIT) {})
            assertEquals(1, bench.clears)
        }

    @Test
    fun aFailureAfterLaunchClearsTheVisit() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it) }
            sceneRun(bench, FakeThor { now() }.apply { listed = false }).run(VISIT) {}
            assertEquals(1, bench.clears)
        }

    @Test
    fun aCancelledVisitIsCleared() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it) }
            val run = launch { sceneRun(bench, FakeThor { now() }).run(VISIT) {} }
            advanceTimeBy(30_000)
            run.cancel()
            run.join()
            assertEquals(1, bench.clears)
        }

    @Test
    fun aMeasuredVisitIsntCleared() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it) }
            assertIs<VisitOutcome.Measured>(sceneRun(bench, FakeThor { now() }).run(VISIT) {})
            assertEquals(0, bench.clears)
        }

    @Test
    fun aFailedVisitPassesItsReason() =
        runTest {
            val bench =
                FakeBench(this) {
                    it.event(SceneEvent.Started)
                    it.event(SceneEvent.Loaded(PROPERTIES))
                    it.event(SceneEvent.Failed("device lost"))
                }
            assertEquals(VisitOutcome.Failed("device lost"), sceneRun(bench, FakeThor { now() }).run(VISIT) {})
            assertEquals(1, bench.clears)
        }

    @Test
    fun aVisitThatLostTheScreenIsInterrupted() =
        runTest {
            val bench =
                FakeBench(this) {
                    it.event(SceneEvent.Started)
                    it.event(SceneEvent.Loaded(PROPERTIES))
                    it.event(SceneEvent.Interrupted)
                }
            assertEquals(VisitOutcome.Interrupted, sceneRun(bench, FakeThor { now() }).run(VISIT) {})
            assertEquals(1, bench.clears)
        }

    @Test
    fun aVisitThatNeverStartsFailsWithItsReason() =
        runTest {
            val bench = FakeBench(this) { it.send(VisitSignal.NotStarted("Muninn Bench's visit didn't start")) }
            assertEquals(
                VisitOutcome.Failed("Muninn Bench's visit didn't start"),
                sceneRun(bench, FakeThor { now() }).run(VISIT) {},
            )
        }

    @Test
    fun aVisitDoneAfterOnePassFails() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it, passes = listOf(PassKind.FIRST)) }
            assertEquals(
                VisitOutcome.Failed("the visit ended before both passes"),
                sceneRun(bench, FakeThor { now() }).run(VISIT) {},
            )
        }

    @Test
    fun aDeadVisitFails() =
        runTest {
            val bench =
                FakeBench(this) {
                    wholeVisit(it, passes = listOf(PassKind.FIRST), done = false)
                    it.send(VisitSignal.Died)
                }
            assertEquals(VisitOutcome.Failed(CRASHED), sceneRun(bench, FakeThor { now() }).run(VISIT) {})
        }

    @Test
    fun deathAfterDoneIsIgnored() =
        runTest {
            val bench =
                FakeBench(this) {
                    wholeVisit(it)
                    it.send(VisitSignal.Died)
                }
            assertIs<VisitOutcome.Measured>(sceneRun(bench, FakeThor { now() }).run(VISIT) {})
            assertEquals(0, bench.clears)
        }

    @Test
    fun aSilentVisitTimesOutAndIsCleared() =
        runTest {
            val bench =
                FakeBench(this) {
                    it.event(SceneEvent.Started)
                    awaitCancellation()
                }
            assertEquals(
                VisitOutcome.Failed("Muninn Bench stopped answering"),
                sceneRun(bench, FakeThor { now() }).run(VISIT) {},
            )
            assertEquals(90_000L, testScheduler.currentTime)
            assertEquals(1, bench.clears)
        }

    @Test
    fun noShizukuFailsBeforeLaunching() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it) }
            val thor = FakeThor { now() }.apply { unavailable = true }
            assertEquals(VisitOutcome.Failed("Shizuku isn't running"), sceneRun(bench, thor).run(VISIT) {})
            assertEquals(0, bench.launches)
            assertEquals(0, bench.clears)
        }

    @Test
    fun aPrepareFailureStopsBeforeLaunching() =
        runTest {
            val bench =
                FakeBench(this) { wholeVisit(it) }.apply { prepared = PrepareState.Failed("the scene didn't download") }
            assertEquals(
                VisitOutcome.Failed("the scene didn't download"),
                sceneRun(bench, FakeThor { now() }).run(VISIT) {},
            )
            assertEquals(0, bench.launches)
        }

    @Test
    fun noLayerFails() =
        runTest {
            val bench = FakeBench(this) { wholeVisit(it) }
            assertEquals(
                VisitOutcome.Failed("Muninn couldn't find the scene's frames"),
                sceneRun(bench, FakeThor { now() }.apply { listed = false }).run(VISIT) {},
            )
        }

    @Test
    fun losingShizukuWhileMeasuringFails() =
        runTest {
            val thor = FakeThor { now() }
            val bench =
                FakeBench(this) {
                    launch {
                        delay(30_000)
                        thor.unavailable = true
                    }
                    wholeVisit(it)
                }
            assertEquals(VisitOutcome.Failed("Shizuku stopped answering"), sceneRun(bench, thor).run(VISIT) {})
            assertEquals(1, bench.clears)
        }

    @Test
    fun aFirstFrameAfterTheWarmUpIsStillFound() =
        runTest {
            // A driver compiling its first pipelines draws nothing until 15 s in, so the visit
            // says it is measuring late, from a start 5 s before.
            val thor = FakeThor { now() }.apply { firstFrameNs = 15 * NS_PER_SECOND }
            val bench =
                FakeBench(this) {
                    it.event(SceneEvent.Started)
                    it.event(SceneEvent.Loaded(PROPERTIES))
                    it.event(SceneEvent.Warming(PassKind.FIRST, 0))
                    delay(15_000)
                    it.event(SceneEvent.Measuring(PassKind.FIRST, WARM_UP_MS * NS_PER_MS, 50 * NS_PER_SECOND))
                    delay(35_000)
                    it.event(SceneEvent.PassDone(PassKind.FIRST, 2_100, 8_000_000, 24))
                    wholeVisit(it, passes = listOf(PassKind.STEADY), done = false)
                    it.event(SceneEvent.Done)
                }
            val measured = assertIs<VisitOutcome.Measured>(sceneRun(bench, thor).run(VISIT) {})
            assertEquals(false, measured.first.capture.complete)
            assertEquals(true, measured.steady.capture.complete)
        }
}
