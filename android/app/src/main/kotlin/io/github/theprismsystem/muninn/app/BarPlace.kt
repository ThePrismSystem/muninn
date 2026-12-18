package io.github.theprismsystem.muninn.app

import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** The run bar's top-left corner on the top screen, in pixels. */
data class BarPlace(
    val x: Int,
    val y: Int,
)

/** Where the owner left the bar for a player, or the top-left corner inset by [inset]. */
fun chosenPlace(
    saved: BarPlace?,
    inset: Int,
): BarPlace = saved ?: BarPlace(inset, inset)

/**
 * Where the bar shows: [chosen], moved just far enough that the whole [bar] is on [screen]. The
 * one place both drags and size changes go through, so a bar that grows at an edge comes back
 * when it shrinks.
 */
fun shownPlace(
    chosen: BarPlace,
    bar: IntSize,
    screen: IntSize,
): BarPlace =
    BarPlace(
        chosen.x.coerceIn(0, (screen.width - bar.width).coerceAtLeast(0)),
        chosen.y.coerceIn(0, (screen.height - bar.height).coerceAtLeast(0)),
    )

fun barPlaceKey(player: String): String = "barPlace.$player"

fun BarPlace.encoded(): String = "$x,$y"

fun barPlaceOf(text: String?): BarPlace? {
    val parts = text?.split(',')?.mapNotNull { it.toIntOrNull() }
    return parts?.takeIf { it.size == 2 }?.let { BarPlace(it[0], it[1]) }
}

/**
 * Follows a drag of the bar in screen coordinates. The window moves under the finger, so the
 * pointer's position inside it says nothing; the raw position on the screen does.
 */
class BarMover(
    chosen: BarPlace,
) {
    var chosen: BarPlace = chosen
        private set
    private var start = chosen
    private var downX = 0f
    private var downY = 0f

    /**
     * A drag starts where the bar [shown] is, which can differ from [chosen] near an edge. [chosen]
     * changes only once the bar moves, so a tap leaves it where the owner put it.
     */
    fun down(
        shown: BarPlace,
        rawX: Float,
        rawY: Float,
    ) {
        start = shown
        downX = rawX
        downY = rawY
    }

    fun move(
        rawX: Float,
        rawY: Float,
    ): BarPlace {
        chosen = BarPlace(start.x + (rawX - downX).roundToInt(), start.y + (rawY - downY).roundToInt())
        return chosen
    }

    /** Where the drag ends: on screen, and the place kept for the player. */
    fun up(
        bar: IntSize,
        screen: IntSize,
    ): BarPlace {
        chosen = shownPlace(chosen, bar, screen)
        return chosen
    }
}
