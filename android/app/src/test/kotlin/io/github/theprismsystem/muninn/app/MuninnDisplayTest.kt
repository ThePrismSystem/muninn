package io.github.theprismsystem.muninn.app

import org.junit.Test
import kotlin.test.assertEquals

class MuninnDisplayTest {
    private val first = Any()
    private val second = Any()

    @Test
    fun followsTheActivityThatStarted() {
        val display = MuninnDisplay()
        assertEquals(null, display.current.value)
        display.started(first, 2)
        assertEquals(2, display.current.value)
        display.stopped(first)
        assertEquals(null, display.current.value)
    }

    @Test
    fun anActivityStoppingAfterAnotherStartedLeavesItsDisplay() {
        val display = MuninnDisplay()
        display.started(first, 0)
        display.started(second, 0)
        display.stopped(first)
        assertEquals(0, display.current.value)
        display.stopped(second)
        assertEquals(null, display.current.value)
    }
}
