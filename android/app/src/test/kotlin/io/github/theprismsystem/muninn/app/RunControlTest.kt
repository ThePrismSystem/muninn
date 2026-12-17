package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.session.sampleCatalog
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RunControlTest {
    private val catalog = sampleCatalog()
    private val info =
        SessionInfo(
            "switch",
            "eden-duo",
            "tears-of-the-kingdom",
            30.0,
            "Standard",
            "Smart",
            "thor-pro",
            "Adreno 740",
            "b",
            "1",
        )
    private val session =
        Session(
            "id",
            info,
            listOf(CustomDriver("k11mch1", "v26.1.0"), StockDriver("V@0762.10")),
            33.8,
            emptyList(),
            Step.Playing(1, 34.0),
            Entry.RECORDED,
        )

    @Test
    fun asksForThePlayersPackagesAndTheTarget() {
        val request = runRequest(session, catalog)
        assertEquals(catalog.player("eden-duo").packages, request?.packages)
        assertEquals(30.0, request?.targetFps)
        assertNull(runRequest(session.copy(info = info.copy(player = "gone")), catalog))
    }

    @Test
    fun aRecordedSessionThatStillOpensItsPlayerKnowsWhenThePlayerLeftTheCatalog() {
        val gone = session.copy(info = info.copy(player = "gone"))
        assertEquals(false, session.playerGone(catalog))
        assertEquals(true, gone.playerGone(catalog))
        assertEquals(true, gone.copy(step = Step.Switch(1)).playerGone(catalog))
        assertEquals(false, gone.copy(step = Step.Done).playerGone(catalog))
        assertEquals(false, gone.copy(entry = Entry.TYPED).playerGone(catalog))
    }

    @Test
    fun armsNothingWithoutTheCatalogOrWhenThePlayerLeftIt() {
        val control = FakeRunControl()
        val runs = RecordedRuns(control, Dispatchers.Unconfined)
        val switching = session.copy(step = Step.Switch(1))
        val gone = info.copy(player = "gone")
        runs.synced(switching.copy(info = gone), session.copy(info = gone), SessionAction.Ready, catalog)
        runs.synced(switching, session, SessionAction.Ready, null)
        assertEquals(emptyList(), control.armed)
        runs.synced(switching, session, SessionAction.Ready, catalog)
        assertEquals(1, control.armed.size)
    }

    @Test
    fun aCaptureOnlyMovesARecordedSessionThatIsPlaying() {
        val control = FakeRunControl()
        val runs = RecordedRuns(control, Dispatchers.Unconfined)
        val capture = RunCapture(34.0, 36.5, listOf(1L, 2L), gaps = 0)
        assertEquals(Step.Captured(1, capture), runs.captured(session, capture)?.step)
        assertNull(runs.captured(session.copy(entry = Entry.TYPED), capture))
        assertNull(runs.captured(session.copy(step = Step.Switch(1)), capture))
        assertNull(runs.captured(null, capture))
        assertEquals(4, control.disarms)
    }

    @Test
    fun namesAPlayerOrGameMissingFromTheCatalogByItsId() {
        val view = runView(session.copy(info = info.copy(player = "gone", game = "lost")), catalog)
        assertEquals("gone", view.player)
        assertEquals("lost", view.game)
    }

    @Test
    fun showsTheSessionAsItStands() {
        val view = runView(session, catalog)
        assertEquals(session.info.player, view.playerId)
        assertEquals("Stock", view.driver)
        assertEquals("Eden Duo", view.player)
        assertEquals(driverCount(session), view.count)
        assertEquals(runLines(session, catalog), view.lines)
        assertEquals(33.8, view.sessionStartTempC)
        assertEquals(30.0, view.targetFps)
    }
}
