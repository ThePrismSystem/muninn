package io.github.theprismsystem.muninn.submit

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatusTextTest {
    @Test
    fun saysWhyASessionIsStillWaiting() {
        assertEquals("Waiting to send", statusText(SentState.Waiting(null)))
        assertEquals(
            "Waiting to send. Muninn couldn't reach the server.",
            statusText(SentState.Waiting(WaitReason.OFFLINE)),
        )
        assertEquals(
            "Waiting to send. The server is busy, so Muninn tries again later.",
            statusText(SentState.Waiting(WaitReason.BUSY)),
        )
        assertEquals(
            "Waiting to send. This Thor has sent 20 sessions today.",
            statusText(SentState.Waiting(WaitReason.DAILY_LIMIT)),
        )
        assertEquals(
            "Waiting to send. Too many new devices signed up from this network today.",
            statusText(SentState.Waiting(WaitReason.NEW_DEVICES)),
        )
        assertEquals(
            "Waiting to send. Check the Thor's date and time.",
            statusText(SentState.Waiting(WaitReason.CLOCK)),
        )
        assertEquals(
            "Waiting to send. Muninn couldn't sign it on this Thor, so it tries again later.",
            statusText(SentState.Waiting(WaitReason.SIGNING)),
        )
    }

    @Test
    fun saysWhereTheServerHasIt() {
        assertEquals("Sent. Checked within the hour.", statusText(SentState.Received("pending")))
        assertEquals("Counted. It's in the results after tonight's update.", statusText(SentState.Received("accepted")))
        assertEquals(
            "Held for review, because it's far from other owners' results.",
            statusText(SentState.Received("held")),
        )
        assertEquals("Hidden by the maintainer.", statusText(SentState.Received("hidden")))
        assertEquals(
            "Sent. Update Muninn to see its status.",
            statusText(SentState.Received("a status from a newer API")),
        )
        assertEquals(
            "The server lost it. Sending it again gives it a new id.",
            statusText(SentState.Lost),
        )
        val issues = listOf(Issue("runs.0.averageFps", "is above the panel's 120 Hz"), Issue("game", "isn't known"))
        assertEquals(
            "Refused: runs.0.averageFps is above the panel's 120 Hz; game isn't known",
            statusText(SentState.Received("refused", issues)),
        )
        assertEquals("Couldn't be sent (invalid_body).", statusText(SentState.Failed("invalid_body")))
    }

    @Test
    fun knowsWhichStatesAreFinal() {
        listOf("accepted", "refused", "hidden").forEach { assertTrue(isFinal(SentState.Received(it)), it) }
        listOf("pending", "held").forEach { assertFalse(isFinal(SentState.Received(it)), it) }
        // A status from a newer API stops the checks; a later Muninn that knows it reads it again.
        assertTrue(isFinal(SentState.Received("a status from a newer API")))
        assertTrue(isFinal(SentState.Lost))
        assertTrue(isFinal(SentState.Failed("conflict")))
        assertFalse(isFinal(SentState.Waiting(WaitReason.BUSY)))
    }
}
