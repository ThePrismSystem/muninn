package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.submit.ApiResult
import io.github.theprismsystem.muninn.submit.Received
import io.github.theprismsystem.muninn.submit.SentState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Record when the outbox or the phone's storage can't go on as usual. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SessionStorageTest : SessionHarness() {
    @Test
    fun sendsALostSessionAgainUnderANewId() {
        api.registrations += ApiResult.Ok("d".repeat(64))
        api.uploads += ApiResult.Ok(Received("pending"))
        val model = done().run(SessionAction.Submit)
        val first =
            model.state.value.sent
                .single()
                .submission.id
        api.statuses += ApiResult.Refused(404, "not_found", "There's no session with that id.")
        api.uploads += ApiResult.Ok(Received("pending"))
        nextId = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"
        model.run(SessionAction.SendNow, SessionAction.ResendSent(first))
        val sent =
            model.state.value.sent
                .single()
        assertEquals(SentState.Received("pending"), sent.state)
        assertEquals(listOf(first, nextId), api.uploaded.map { it.first })
    }

    @Test
    fun keepsTheSessionAndSaysSoWhenTheDiskIsFull() {
        val model = done()
        outboxDisk.full = true
        model.run(SessionAction.Submit)
        assertTrue(model.state.value.notSaved)
        assertEquals(
            Step.Done,
            model.state.value.session
                ?.step,
        )
        assertEquals(emptyList(), model.state.value.sent)
        outboxDisk.full = false
        model.run(SessionAction.Submit)
        assertFalse(model.state.value.notSaved)
        assertNull(model.state.value.session)
        assertEquals(1, model.state.value.sent.size)
    }

    @Test
    fun goesOnInMemoryWhenTheSessionCantBeSaved() {
        val model = started()
        sessionDisk.full = true
        model.run(SessionAction.SkipWait, SessionAction.Save("27.8", "20.1", Glitches.NONE))
        assertTrue(model.state.value.notSaved)
        assertEquals(
            Step.Switch(1),
            model.state.value.session
                ?.step,
        )
        // The disk still holds the session as Start left it.
        assertEquals(Step.Switch(0), store().load()?.step)
        sessionDisk.full = false
        model.run(SessionAction.Ready)
        assertFalse(model.state.value.notSaved)
        assertEquals(model.state.value.session, store().load())
    }

    @Test
    fun saysWhenItSetTheSessionInProgressAside() {
        dir("session").mkdirs()
        File(dir("session"), "session.json").writeText("""{"id":""")
        val model = model()
        assertTrue(model.state.value.sessionSetAside)
        assertNull(model.state.value.session)
        model.run(SessionAction.Edit { ready }, SessionAction.Start)
        assertFalse(model.state.value.sessionSetAside)
    }

    @Test
    fun listsAnOutboxFileItCantReadUntilTheOwnerDiscardsIt() {
        val unreadable = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"
        dir("submit/outbox").mkdirs()
        File(dir("submit/outbox"), "$unreadable.json").writeText("""{"submission":""")
        val model = model()
        assertEquals(listOf(unreadable), model.state.value.unreadable)
        model.run(SessionAction.DiscardSent(unreadable))
        assertEquals(emptyList(), model.state.value.unreadable)
    }
}
