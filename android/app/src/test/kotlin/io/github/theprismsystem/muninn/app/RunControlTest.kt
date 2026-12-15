package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.session.sampleCatalog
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
    fun showsTheSessionAsItStands() {
        val view = runView(session, catalog)
        assertEquals("Stock", view.driver)
        assertEquals("Eden Duo", view.player)
        assertEquals(driverCount(session), view.count)
        assertEquals(runLines(session, catalog), view.lines)
        assertEquals(33.8, view.sessionStartTempC)
        assertEquals(30.0, view.targetFps)
    }
}
