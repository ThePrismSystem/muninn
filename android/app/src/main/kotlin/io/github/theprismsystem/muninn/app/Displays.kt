package io.github.theprismsystem.muninn.app

import android.view.Display

/**
 * Whether a display with these flags can show a Presentation: Android allows one only on a
 * public presentation display.
 */
fun canHoldPresentation(flags: Int): Boolean =
    flags and (Display.FLAG_PRESENTATION or Display.FLAG_PRIVATE) == Display.FLAG_PRESENTATION

/**
 * The display for the bottom screen: a presentation display, else any other in [all], which
 * holds only displays that [canHoldPresentation]. Never the app's own, and never the built-in
 * one, where a Presentation can't show.
 */
fun bottomDisplay(
    presentation: List<Int>,
    all: List<Int>,
    own: Int,
): Int? {
    val free = { display: Int -> display != own && display != Display.DEFAULT_DISPLAY }
    return presentation.firstOrNull(free) ?: all.firstOrNull(free)
}
