package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

private val neverAsked: () -> Boolean? = { fail("asked for permission") }

private fun status(
    installed: Boolean = true,
    running: Boolean = true,
    preV11: Boolean = false,
    permitted: () -> Boolean? = neverAsked,
): ShizukuStatus = shizukuStatus(installed, running, preV11, permitted)

class ShizukuStatusTest {
    @Test
    fun saysWhenShizukuIsNotInstalled() {
        assertEquals(ShizukuStatus.NOT_INSTALLED, status(installed = false, running = true, preV11 = true))
    }

    @Test
    fun saysWhenShizukuIsNotRunning() {
        assertEquals(ShizukuStatus.NOT_RUNNING, status(running = false, preV11 = true))
    }

    @Test
    fun saysWhenShizukuIsTooOld() {
        assertEquals(ShizukuStatus.OUTDATED, status(preV11 = true))
    }

    @Test
    fun saysWhenMuninnIsNotAllowed() {
        assertEquals(ShizukuStatus.NO_PERMISSION, status(permitted = { false }))
    }

    @Test
    fun saysShizukuIsNotRunningWhenItStopsAnsweringAfterThePing() {
        assertEquals(ShizukuStatus.NOT_RUNNING, status(permitted = { null }))
    }

    @Test
    fun saysWhenShizukuIsReady() {
        assertEquals(ShizukuStatus.READY, status(permitted = { true }))
    }
}
