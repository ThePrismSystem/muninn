package io.github.theprismsystem.muninn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.theprismsystem.muninn.app.ConfirmPress
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.Motion
import io.github.theprismsystem.muninn.ui.theme.Size

/** A clickable control's interaction source and whether it holds focus. */
class Focusable(
    val interaction: MutableInteractionSource,
    focusedState: State<Boolean>,
) {
    val focused by focusedState
    val press = ConfirmPress()
}

/**
 * One control's focus and press state, kept across recompositions. Each control recomposes on
 * every frame of its focus fade, so a fresh press here would forget an A that went down during it.
 */
@Composable
fun rememberFocusable(): Focusable {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState()
    return remember(interaction, focused) { Focusable(interaction, focused) }
}

/** The keys that press a focused control: A, the D-pad center and Enter. */
private val ConfirmKeys = setOf(Key.ButtonA, Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/**
 * A pressable control that can always take focus. Compose's clickable can't take focus in
 * touch mode, where the Thor starts, so a controller would find nothing focused at launch.
 * This one presses on A, the D-pad center, Enter or a tap, and draws no ripple: the blue
 * focus treatment is the state Muninn shows.
 */
fun Modifier.control(
    focusable: Focusable,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
): Modifier =
    semantics(mergeDescendants = true) {
        this.role = role
        onClick {
            onClick()
            true
        }
        if (!enabled) disabled()
    }.onKeyEvent { event ->
        val confirm = enabled && event.key in ConfirmKeys
        if (confirm && focusable.press.completes(down = event.type == KeyEventType.KeyDown)) onClick()
        confirm
    }.pointerInput(enabled, onClick) {
        if (enabled) detectTapGestures(onTap = { onClick() })
    }.onFocusChanged { if (!it.isFocused) focusable.press.cancel() }
        .focusable(enabled, focusable.interaction)

/** The fill, edge and edge width a control shows, given whether it holds focus. */
@Immutable
class Frame(
    val fill: Color,
    val edge: Color,
    val width: Dp,
)

/**
 * True while the bottom screen's game picker takes the D-pad: the top screen's focus stays
 * where it is but draws at rest, so only one place on the two screens looks selected.
 */
val LocalQuietFocus = compositionLocalOf { false }

/** Focus fill plus a 2 dp focus-blue border, fading in over 120 ms; the rest colors otherwise. */
@Composable
fun animateFrame(
    focused: Boolean,
    rest: Color = Color.Transparent,
    restBorder: Color = Color.Transparent,
    restBorderWidth: Dp = Size.seam,
): Frame {
    val colors = LocalSplitsColors.current
    val shown = focused && !LocalQuietFocus.current
    val fill by animateColorAsState(
        if (shown) colors.focusFill else rest,
        tween(Motion.FOCUS_FADE_MS),
        label = "fill",
    )
    val edge by animateColorAsState(
        if (shown) colors.focus else restBorder,
        tween(Motion.FOCUS_FADE_MS),
        label = "edge",
    )
    return Frame(fill, edge, if (shown) Size.focusBorder else restBorderWidth)
}

fun Modifier.frame(
    frame: Frame,
    shape: Shape,
): Modifier = background(frame.fill, shape).border(frame.width, frame.edge, shape)
