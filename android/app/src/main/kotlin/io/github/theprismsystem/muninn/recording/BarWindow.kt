package io.github.theprismsystem.muninn.recording

import android.view.View
import android.view.WindowManager
import androidx.compose.ui.unit.IntSize
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.app.BarMover
import io.github.theprismsystem.muninn.app.BarPlace
import io.github.theprismsystem.muninn.app.Settings
import io.github.theprismsystem.muninn.app.chosenPlace
import io.github.theprismsystem.muninn.app.shownPlace

/**
 * The run bar's window: it opens where the owner left it over [player], follows a drag, stays on
 * screen as its content grows, and keeps the place for [player] when a drag ends.
 */
@DeviceOnly
internal class BarWindow(
    private val params: WindowManager.LayoutParams,
    private val settings: Settings,
    private val player: String?,
    inset: Int,
) {
    private val mover = BarMover(chosenPlace(player?.let(settings::barPlace), inset))
    private var windows: WindowManager? = null
    private var view: View? = null
    private var size = IntSize.Zero

    init {
        place(mover.chosen)
    }

    fun attach(
        windows: WindowManager,
        view: View,
    ) {
        this.windows = windows
        this.view = view
        place(mover.chosen)
    }

    fun resized(size: IntSize) {
        this.size = size
        place(mover.chosen)
    }

    fun down(
        rawX: Float,
        rawY: Float,
    ) = mover.down(BarPlace(params.x, params.y), rawX, rawY)

    fun move(
        rawX: Float,
        rawY: Float,
    ) = place(mover.move(rawX, rawY))

    fun end() {
        val kept = mover.up(size, screen())
        place(kept)
        player?.let { settings.setBarPlace(it, kept) }
    }

    private fun screen(): IntSize =
        windows?.currentWindowMetrics?.bounds?.let { IntSize(it.width(), it.height()) }
            ?: IntSize(Int.MAX_VALUE, Int.MAX_VALUE)

    private fun place(at: BarPlace) {
        val shown = shownPlace(at, size, screen())
        params.x = shown.x
        params.y = shown.y
        val shownView = view ?: return
        windows?.updateViewLayout(shownView, params)
    }
}
