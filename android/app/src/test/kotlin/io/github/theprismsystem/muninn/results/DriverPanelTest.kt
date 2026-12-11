package io.github.theprismsystem.muninn.results

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DriverPanelTest {
    private val view = playerView(sample, eden, UTC)

    @Test
    fun showsARankedDriversGraphAndItsLeadInEachGame() {
        val panel = driverPanel(sample, view, K)
        assertEquals("K11MCH1 AdrenoTools drivers v26.1.0", panel.heading)
        assertEquals("Switch · Eden Duo · Adreno 740", panel.breadcrumb)
        assertEquals("K11MCH1/AdrenoToolsDrivers · release v26.1.0", panel.sourceLine)
        assertEquals("https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v26.1.0", panel.releaseUrl)
        assertEquals(view.graphs.single { it.driver == K }.points, panel.graph)
        assertNull(panel.note)
        assertEquals(view.games.map { it.number }, panel.games.map { it.number })
        val tears = panel.games.single { it.game == "tears-of-the-kingdom" }
        val cell =
            view.games
                .single { it.game == "tears-of-the-kingdom" }
                .cells
                .single { it.driver == K }
        assertEquals(cell.delta, tears.delta)
        assertTrue(tears.best)
    }

    @Test
    fun saysStockIsTheReferenceAndStillListsTheGames() {
        val panel = driverPanel(sample, view, "stock")
        assertEquals("Stock", panel.heading)
        assertNull(panel.sourceLine)
        assertNull(panel.releaseUrl)
        assertNull(panel.graph)
        assertEquals("The Thor's built-in driver. Every lead is measured against it.", panel.note)
        assertEquals(30, panel.games.size)
        assertTrue(panel.games.all { it.delta == null && !it.best })
    }

    @Test
    fun saysWhyADriverIsntRankedAndStillListsTheGames() {
        val panel = driverPanel(sample, view, "purple-turnip@T21")
        assertEquals("Mr. Purple Turnip T21", panel.heading)
        assertEquals("MrPurple666/purple-turnip · release T21", panel.sourceLine)
        assertNull(panel.graph)
        assertEquals("Not ranked yet: needs 1\u00A0more device.", panel.note)
        assertEquals(30, panel.games.size)
        assertTrue(panel.games.all { it.delta == null })
    }
}
