package io.github.theprismsystem.muninn.app

import androidx.compose.ui.unit.IntSize
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BarPlaceTest {
    private val screen = IntSize(1920, 1080)
    private val bar = IntSize(900, 100)

    @Test
    fun startsAtTheTopLeft() {
        assertEquals(BarPlace(28, 28), chosenPlace(null, inset = 28))
        assertEquals(BarPlace(600, 400), chosenPlace(BarPlace(600, 400), inset = 28))
    }

    @Test
    fun keepsASavedPlaceOnScreen() {
        assertEquals(BarPlace(1020, 980), shownPlace(BarPlace(1800, 1050), bar, screen))
        assertEquals(BarPlace(0, 0), shownPlace(BarPlace(-50, -10), bar, screen))
        // Saved on a wider screen.
        assertEquals(BarPlace(1020, 30), shownPlace(BarPlace(2400, 30), bar, screen))
        assertEquals(BarPlace(0, 30), shownPlace(BarPlace(500, 30), IntSize(2000, 100), screen))
    }

    @Test
    fun followsADragInScreenCoordinates() {
        val mover = BarMover(BarPlace(28, 28))
        mover.down(BarPlace(28, 28), 100f, 50f)
        assertEquals(BarPlace(328, 128), mover.move(400f, 150f))
        assertEquals(BarPlace(-72, 28), mover.move(0f, 50f))
        // Let go past the edge, the bar stays where it shows.
        assertEquals(BarPlace(0, 28), mover.up(bar, screen))
        assertEquals(BarPlace(0, 28), mover.chosen)
    }

    @Test
    fun startsADragWhereTheBarShows() {
        val mover = BarMover(BarPlace(1800, 28))
        mover.down(shownPlace(mover.chosen, bar, screen), 1500f, 60f)
        assertEquals(BarPlace(1010, 28), mover.move(1490f, 60f))
    }

    @Test
    fun aTapKeepsThePlaceChosen() {
        // Pushed in from the right edge while the bar is wide; a tap on its button moves nothing.
        val mover = BarMover(BarPlace(1520, 28))
        mover.down(shownPlace(mover.chosen, bar, screen), 1600f, 60f)
        assertEquals(BarPlace(1520, 28), mover.chosen)
    }

    @Test
    fun growsBackFromTheRightEdge() {
        val chosen = BarPlace(1520, 28)
        val small = IntSize(400, 100)
        assertEquals(chosen, shownPlace(chosen, small, screen))
        assertEquals(BarPlace(1020, 28), shownPlace(chosen, bar, screen))
        assertEquals(chosen, shownPlace(chosen, small, screen))
    }

    @Test
    fun keysThePlaceByPlayer() {
        assertEquals("barPlace.cemu", barPlaceKey("cemu"))
        assertNotEquals(barPlaceKey("cemu"), barPlaceKey("eden-duo"))
    }

    @Test
    fun storesAPlaceAsText() {
        assertEquals(BarPlace(12, -3), barPlaceOf(BarPlace(12, -3).encoded()))
        assertNull(barPlaceOf(null))
        assertNull(barPlaceOf("12"))
        assertNull(barPlaceOf("a,b"))
    }
}
