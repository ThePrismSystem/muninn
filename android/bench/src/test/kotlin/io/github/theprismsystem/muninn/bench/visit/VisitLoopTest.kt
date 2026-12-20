package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.SceneEvent
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val MS = 1_000_000L
private const val SECOND = 1_000_000_000L

/** A renderer on a fake clock: each frame takes [frameNs] and reports scripted GPU times. */
private class FakeRenderer(
    private val clock: FakeClock,
    private val frameNs: Long = 2 * MS,
    private val gpuTimes: List<Long> = listOf(NO_TIMING),
    private val failOnFrame: Int? = null,
) : Renderer {
    val starts = mutableListOf<Long>()
    private val seen = mutableSetOf<Int>()
    override var pipelinesBuilt = 0
        private set

    override fun frame(
        pose: FloatArray,
        pipelinesInUse: Int,
        seconds: Float,
    ): Long {
        if (starts.size == failOnFrame) throw RendererFailure("device lost")
        starts += clock.now
        (0 until pipelinesInUse).forEach { if (seen.add(it)) pipelinesBuilt += 1 }
        clock.now += frameNs
        return gpuTimes[(starts.size - 1) % gpuTimes.size]
    }

    /** The frames drawn before each call to [buildPipelines]. */
    val builtAfterFrames = mutableListOf<Int>()

    override fun buildPipelines() {
        builtAfterFrames += starts.size
        pipelinesBuilt += 1
    }
}

private class FakeClock {
    var now = 1_000 * SECOND
}

class VisitLoopTest {
    private val clock = FakeClock()
    private val events = mutableListOf<SceneEvent>()

    private fun run(
        renderer: Renderer = FakeRenderer(clock),
        work: WorkDescription = WorkDescription(),
        interrupted: () -> Boolean = { false },
    ) = VisitLoop(
        SceneVisit(CONTRACT_VERSION, null, work),
        renderer,
        { clock.now },
        { if (it > clock.now) clock.now = it },
        interrupted,
        events::add,
    ).run()

    private inline fun <reified T : SceneEvent> all() = events.filterIsInstance<T>()

    @Test
    fun sendsBothPassesInOrder() {
        run()
        assertEquals(
            listOf(
                "Warming FIRST",
                "Measuring FIRST",
                "PassDone FIRST",
                "Warming STEADY",
                "Measuring STEADY",
                "PassDone STEADY",
                "Done",
            ),
            events.map {
                when (it) {
                    is SceneEvent.Warming -> "Warming ${it.pass}"
                    is SceneEvent.Measuring -> "Measuring ${it.pass}"
                    is SceneEvent.PassDone -> "PassDone ${it.pass}"
                    else -> it.javaClass.simpleName
                }
            },
        )
    }

    @Test
    fun theSteadyPassStartsWithEveryPipelineBuilt() {
        val renderer = FakeRenderer(clock)
        run(renderer)
        val firstPassFrames = renderer.starts.count { it < all<SceneEvent.Warming>().last().startNs }
        assertEquals(listOf(firstPassFrames), renderer.builtAfterFrames)
        // What the build between the passes made counts for neither pass.
        assertEquals(0, all<SceneEvent.PassDone>().last().pipelinesBuilt)
    }

    @Test
    fun measuringStartsAfterTheWarmUp() {
        run()
        val warming = all<SceneEvent.Warming>().first()
        val measuring = all<SceneEvent.Measuring>().first()
        assertEquals(warming.startNs + 10 * SECOND, measuring.startNs)
        assertEquals(measuring.startNs + 40 * SECOND, measuring.endNs)
    }

    @Test
    fun framesArePaced() {
        val renderer = FakeRenderer(clock)
        run(renderer)
        assertTrue(
            renderer.starts
                .take(200)
                .zipWithNext()
                .all { (a, b) -> b - a == 16_666_666L },
        )
    }

    @Test
    fun countsOnlyTheMeasuredFrames() {
        run()
        all<SceneEvent.PassDone>().forEach { assertTrue(it.frames in 2399..2401, "${it.frames} frames") }
    }

    @Test
    fun usesTheMedianGpuTime() {
        run(FakeRenderer(clock, gpuTimes = listOf(5 * MS, 9 * MS, 7 * MS)))
        assertEquals(listOf(7 * MS, 7 * MS), all<SceneEvent.PassDone>().map { it.gpuNsPerFrame })
    }

    @Test
    fun noTimingGivesNull() {
        run()
        all<SceneEvent.PassDone>().forEach { assertNull(it.gpuNsPerFrame) }
    }

    @Test
    fun reportsPipelinesBuiltPerPass() {
        run()
        assertEquals(listOf(96, 0), all<SceneEvent.PassDone>().map { it.pipelinesBuilt })
    }

    @Test
    fun aRendererFailureEndsTheVisit() {
        run(FakeRenderer(clock, failOnFrame = 10))
        assertEquals(SceneEvent.Failed("device lost"), events.last())
        assertTrue(SceneEvent.Done !in events)
    }

    @Test
    fun anInterruptionEndsTheVisit() {
        val start = clock.now
        run(interrupted = { clock.now - start > 5 * SECOND })
        assertEquals(SceneEvent.Interrupted, events.last())
        assertTrue(all<SceneEvent.PassDone>().isEmpty())
    }

    @Test
    fun aDriverFailureAfterTheScreenIsLostIsAnInterruption() {
        var lost = false
        val renderer =
            object : Renderer {
                override val pipelinesBuilt = 0

                override fun frame(
                    pose: FloatArray,
                    pipelinesInUse: Int,
                    seconds: Float,
                ): Long {
                    // The surface goes while the frame is drawn, and the driver fails on it.
                    lost = true
                    throw RendererFailure("vkQueuePresentKHR returned -1000000000")
                }

                override fun buildPipelines() = Unit
            }
        run(renderer, interrupted = { lost })
        assertEquals(SceneEvent.Interrupted, events.last())
    }

    @Test
    fun aFailureNamesTheDriverOnlyWhileTheVisitHasTheScreen() {
        assertEquals(SceneEvent.Failed("device lost"), failureOrInterruption("device lost", interrupted = false))
        assertEquals(SceneEvent.Interrupted, failureOrInterruption("device lost", interrupted = true))
    }

    @Test
    fun aWorkDescriptionWithAProblemFailsTheVisit() {
        val renderer = FakeRenderer(clock)
        run(renderer, WorkDescription(trianglesPerDraw = 0))
        assertEquals(listOf<SceneEvent>(SceneEvent.Failed("trianglesPerDraw must be from 1 to 65536")), events)
        assertTrue(renderer.starts.isEmpty())
    }

    @Test
    fun slowFramesStillEndThePass() {
        run(FakeRenderer(clock, frameNs = 40 * MS))
        val done = all<SceneEvent.PassDone>()
        assertEquals(2, done.size)
        assertTrue(done.all { it.frames in 999..1001 }, "${done.map { it.frames }}")
    }

    @Test
    fun theStartsFollowTheClock() {
        run()
        val warmings = all<SceneEvent.Warming>()
        val firstDone = all<SceneEvent.Measuring>().first().endNs
        assertTrue(warmings[1].startNs >= firstDone)
        assertEquals(PassKind.STEADY, warmings[1].pass)
    }
}
