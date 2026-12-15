package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.ShizukuStatus
import org.junit.Test
import kotlin.test.assertEquals

class RecordReadinessTest {
    @Test
    fun shizukuComesBeforeTheOverlay() {
        assertEquals(
            RecordReadiness.NOT_INSTALLED,
            recordReadiness(ShizukuStatus.NOT_INSTALLED, overlayAllowed = false),
        )
        assertEquals(RecordReadiness.NOT_RUNNING, recordReadiness(ShizukuStatus.NOT_RUNNING, overlayAllowed = false))
        assertEquals(RecordReadiness.OUTDATED, recordReadiness(ShizukuStatus.OUTDATED, overlayAllowed = false))
        assertEquals(
            RecordReadiness.NO_PERMISSION,
            recordReadiness(ShizukuStatus.NO_PERMISSION, overlayAllowed = false),
        )
        assertEquals(RecordReadiness.NO_OVERLAY, recordReadiness(ShizukuStatus.READY, overlayAllowed = false))
        assertEquals(RecordReadiness.READY, recordReadiness(ShizukuStatus.READY, overlayAllowed = true))
    }

    @Test
    fun eachStateNamesWhatToDo() {
        val copy = RecordReadiness.entries.associateWith(::readinessCopy)
        assertEquals(
            listOf(
                "Muninn needs Shizuku",
                "Shizuku isn't running",
                "Shizuku needs an update",
                "Allow Muninn in Shizuku",
                "Let Muninn draw over games",
                "Record a session",
            ),
            copy.values.map { it.title },
        )
        assertEquals(
            listOf(
                "Get Shizuku" to ReadinessAction.GET_SHIZUKU,
                "Open Shizuku" to ReadinessAction.OPEN_SHIZUKU,
                "Get Shizuku" to ReadinessAction.GET_SHIZUKU,
                "Allow Muninn" to ReadinessAction.ALLOW_SHIZUKU,
                "Open the setting" to ReadinessAction.OPEN_OVERLAY_SETTING,
                "Start a session" to ReadinessAction.START_SESSION,
            ),
            copy.values.map { it.action to it.onAction },
        )
        assertEquals(listOf(RecordReadiness.NOT_RUNNING), copy.filterValues { it.note != null }.keys.toList())
        assertEquals(listOf(RecordReadiness.READY), copy.filterValues { !it.checkAgain }.keys.toList())
    }
}
