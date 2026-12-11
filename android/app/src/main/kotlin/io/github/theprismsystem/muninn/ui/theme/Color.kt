package io.github.theprismsystem.muninn.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// DESIGN.md's palette. The app ships dark only.

private val TimerBlack = Color(0xFF0A0C0F)
private val RailBlack = Color(0xFF07080A)
private val Panel = Color(0xFF12151A)
private val ChipFill = Color(0xFF181C22)
private val Seam = Color(0xFF1C2129)
private val SeamStrong = Color(0xFF2A313C)
private val Outline = Color(0xFF3A414C)
private val Chalk = Color(0xFFE8ECF0)
private val TextSoft = Color(0xFFC3CAD2)
private val TextOnFocus = Color(0xFFA7B0BA)
private val Muted = Color(0xFF8A939D)
private val DisabledText = Color(0xFF6B7682)
private val FocusBlue = Color(0xFF2FA8FF)
private val FocusFill = Color(0xFF0E2236)
private val BestGold = Color(0xFFE2B02A)
private val AheadGreen = Color(0xFF2BD46A)
private val BehindRed = Color(0xFFFF5A47)
private val GlitchOrange = Color(0xFFFF8A3D)

/** DESIGN.md's Material 3 mapping. Red is never the error role: it means slower than stock. */
val MuninnColors =
    darkColorScheme(
        background = TimerBlack,
        surface = TimerBlack,
        surfaceContainerLowest = RailBlack,
        surfaceContainer = Panel,
        surfaceContainerHigh = ChipFill,
        onBackground = Chalk,
        onSurface = Chalk,
        onSurfaceVariant = Muted,
        outlineVariant = Seam,
        outline = Outline,
        primary = Chalk,
        onPrimary = TimerBlack,
        secondaryContainer = FocusFill,
        onSecondaryContainer = FocusBlue,
    )

/** The colors Material has no role for: the signal hues, each with one job, and the in-between greys. */
@Immutable
data class SplitsColors(
    val best: Color,
    val ahead: Color,
    val behind: Color,
    val glitch: Color,
    val focus: Color,
    val focusFill: Color,
    val textOnFocus: Color,
    val textSoft: Color,
    val seamStrong: Color,
    val disabledText: Color,
)

val DarkSplits =
    SplitsColors(
        best = BestGold,
        ahead = AheadGreen,
        behind = BehindRed,
        glitch = GlitchOrange,
        focus = FocusBlue,
        focusFill = FocusFill,
        textOnFocus = TextOnFocus,
        textSoft = TextSoft,
        seamStrong = SeamStrong,
        disabledText = DisabledText,
    )

val LocalSplitsColors = staticCompositionLocalOf { DarkSplits }
