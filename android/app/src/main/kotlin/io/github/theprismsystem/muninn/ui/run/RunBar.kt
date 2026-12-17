package io.github.theprismsystem.muninn.ui.run

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.BarButton
import io.github.theprismsystem.muninn.app.BarCopy
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import kotlinx.coroutines.delay

/** DESIGN.md: the pill over the game is timer black at 88%, so it reads over any game without a shadow. */
private const val BAR_FILL = 0.88f
private const val TICK_MS = 100L

private val PillShape = RoundedCornerShape(Radius.pill)

/** The monotonic clock the recorder stamps its phases with, read ten times a second. */
@Composable
fun rememberNowNs(): Long =
    produceState(System.nanoTime()) {
        while (true) {
            delay(TICK_MS)
            value = System.nanoTime()
        }
    }.value

/**
 * The pill over the game on the top screen, where the owner last left it. Touch only: its window
 * never takes focus, so the game keeps the controller.
 */
@Composable
fun RunBar(
    copy: BarCopy,
    onButton: (BarButton) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSplitsColors.current
    // The button sits centered in the pill's height, so its inset is the same on every side.
    val end = if (copy.button == null) Space.lg else (Size.runBar - Size.runBarButton) / 2
    Row(
        modifier
            .height(Size.runBar)
            .background(MaterialTheme.colorScheme.background.copy(alpha = BAR_FILL), PillShape)
            .border(Size.seam, colors.seamStrong, PillShape)
            .padding(start = Space.lg, end = end),
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (copy.live) Box(Modifier.size(Size.runBarDot).background(colors.focus, CircleShape))
        Text(
            copy.text,
            style = MuninnType.label,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Measured after the clock and the button, so a long driver name never squeezes them:
            // Android lays a wrap-content window out at its narrow dialog width first.
            modifier = Modifier.weight(1f, fill = false).widthIn(max = Size.runBarLabel),
        )
        copy.clock?.let { Text(it, style = MuninnType.delta) }
        copy.button?.let { BarAction(it, onButton) }
    }
}

/**
 * Moves the bar with a drag, read in screen coordinates because the window moves under the finger.
 * A tap still reaches the button: a drag consumes its moves, which cancels the button's press.
 */
fun Modifier.barDrag(
    onDown: (rawX: Float, rawY: Float) -> Unit,
    onMove: (rawX: Float, rawY: Float) -> Unit,
    onEnd: () -> Unit,
): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            currentEvent.motionEvent?.let { onDown(it.rawX, it.rawY) }
            var dragging = false
            var pressed = true
            while (pressed) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                pressed = change?.pressed == true
                if (change != null && pressed) {
                    dragging = dragging || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (dragging) {
                        change.consume()
                        event.motionEvent?.let { onMove(it.rawX, it.rawY) }
                    }
                }
            }
            if (dragging) onEnd()
        }
    }

/** Start warm-up is the bar's one primary action, in chalk; Stop and Try again are outlined. */
@Composable
private fun BarAction(
    button: BarButton,
    onButton: (BarButton) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val primary = button == BarButton.START
    val label =
        when (button) {
            BarButton.START -> R.string.start_warm_up
            BarButton.STOP -> R.string.stop_run
            BarButton.RETRY -> R.string.try_again
        }
    Box(
        Modifier
            .height(Size.runBarButton)
            .then(
                if (primary) {
                    Modifier.background(scheme.primary, PillShape)
                } else {
                    Modifier.border(Size.seam, scheme.outline, PillShape)
                },
            ).clip(PillShape)
            .clickable(role = Role.Button) { onButton(button) }
            .padding(horizontal = Size.segmentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(label),
            style = MuninnType.label,
            fontWeight = FontWeight.Bold,
            color = if (primary) scheme.onPrimary else scheme.onSurface,
            maxLines = 1,
        )
    }
}
