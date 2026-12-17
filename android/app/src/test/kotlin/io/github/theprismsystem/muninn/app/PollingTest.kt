package io.github.theprismsystem.muninn.app

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class PollingTest {
    private val dispatcher = StandardTestDispatcher()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle = registry
    }

    @Before
    fun main() = Dispatchers.setMain(dispatcher)

    @After
    fun reset() = Dispatchers.resetMain()

    @Test
    fun pollsOnlyWhileMuninnIsInFront() =
        runTest(dispatcher) {
            val owner = Owner()
            owner.registry.currentState = Lifecycle.State.RESUMED
            var reads = 0
            val job = launch { pollWhileResumed(owner.lifecycle, PERIOD_MS) { reads += 1 } }
            advanceTimeBy(PERIOD_MS * 2 + 1)
            runCurrent()
            assertEquals(2, reads)
            // The game comes to the front: Muninn stops, and so do the reads.
            owner.registry.currentState = Lifecycle.State.CREATED
            advanceTimeBy(PERIOD_MS * 10)
            runCurrent()
            assertEquals(2, reads)
            owner.registry.currentState = Lifecycle.State.RESUMED
            advanceTimeBy(PERIOD_MS + 1)
            runCurrent()
            assertEquals(3, reads)
            job.cancel()
        }

    private companion object {
        const val PERIOD_MS = 5_000L
    }
}
