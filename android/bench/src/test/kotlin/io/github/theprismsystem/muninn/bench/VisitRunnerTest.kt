package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VisitRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val answer = VisitEvent.Answer("""{"error":"vkCreateInstance returned -9"}""")
    private val answered = CheckOutcome.Fails("vkCreateInstance returned -9")

    /** A :visit process that does what each test scripts when it starts and when it's unbound. */
    private class FakeHost(
        val onStart: ((VisitEvent) -> Unit) -> Unit = {},
        val onStop: ((VisitEvent) -> Unit) -> Unit = {},
    ) : VisitHost {
        val calls = mutableListOf<String>()
        var request: VisitRequest? = null
        var tmpExisted = false
        private var events: (VisitEvent) -> Unit = {}

        override suspend fun clearLeftovers() {
            calls += "clear"
        }

        override fun start(
            request: VisitRequest,
            events: (VisitEvent) -> Unit,
        ) {
            calls += "start"
            this.request = request
            tmpExisted = File(request.tmpDir).isDirectory
            this.events = events
            onStart(events)
        }

        // Like the real host, a second stop does nothing.
        override fun stop() {
            if ("stop" in calls) return
            calls += "stop"
            onStop(events)
        }

        override fun kill() {
            calls += "kill"
        }
    }

    private fun runner(host: VisitHost) = VisitRunner(host, folder.root.resolve("adrenotools"))

    @Test
    fun anAnswerIsTheOutcomeOnceTheProcessEnds() =
        runTest {
            val host = FakeHost(onStart = { it(answer) }, onStop = { it(VisitEvent.Died) })
            assertEquals(answered, runner(host).check(File("/drivers/ab"), "vulkan.fake.so"))
            assertEquals(listOf("clear", "start", "stop"), host.calls)
        }

    @Test
    fun anAnswerJustBeforeTheProcessDiesStillCounts() =
        runTest {
            val host =
                FakeHost(onStart = {
                    it(answer)
                    it(VisitEvent.Died)
                })
            assertEquals(answered, runner(host).check(null, null))
            assertFalse("kill" in host.calls)
        }

    @Test
    fun aDeathBeforeAnAnswerIsACrash() =
        runTest {
            val host = FakeHost(onStart = { it(VisitEvent.Died) })
            assertEquals(CheckOutcome.Fails("the driver crashed while loading"), runner(host).check(null, null))
            assertEquals(listOf("clear", "start", "stop"), host.calls)
        }

    @Test
    fun noAnswerWithinAMinuteEndsTheProcess() =
        runTest {
            val host = FakeHost()
            assertEquals(
                CheckOutcome.Fails("the driver didn't answer within 60 seconds"),
                runner(host).check(null, null),
            )
            assertEquals(listOf("clear", "start", "stop", "kill"), host.calls)
        }

    @Test
    fun aProcessThatOutlivesItsAnswerIsEnded() =
        runTest {
            val host = FakeHost(onStart = { it(answer) })
            assertEquals(answered, runner(host).check(null, null))
            assertEquals(listOf("clear", "start", "stop", "kill"), host.calls)
        }

    @Test
    fun aCancelledVisitStillEndsItsProcess() =
        runTest {
            val host = FakeHost()
            val visit = launch { runner(host).check(null, null) }
            advanceTimeBy(1_000)
            runCurrent()
            visit.cancel()
            visit.join()
            assertEquals(listOf("clear", "start", "stop", "kill"), host.calls)
        }

    @Test
    fun theVisitGetsTheDriverAndAFreshFolderItRemovesAfter() =
        runTest {
            val host = FakeHost(onStart = { it(answer) }, onStop = { it(VisitEvent.Died) })
            runner(host).check(File("/drivers/ab"), "vulkan.fake.so")
            val request = host.request!!
            assertEquals("/drivers/ab", request.driverDir)
            assertEquals("vulkan.fake.so", request.libraryName)
            assertTrue(host.tmpExisted)
            assertFalse(File(request.tmpDir).exists())
        }
}
