package io.github.theprismsystem.muninn.ui.run

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.PanelCopy
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.seamBelow
import io.github.theprismsystem.muninn.ui.components.tightPunctuation
import io.github.theprismsystem.muninn.ui.screens.RunList
import io.github.theprismsystem.muninn.ui.screens.StatusLine
import io.github.theprismsystem.muninn.ui.screens.temps
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val TIMER_MIN = 48.sp
private val TIMER_STEP = 4.sp

/**
 * The bottom screen during the search, the warm-up and the capture, display only: the game, the
 * session's splits with the current driver as the live row, the clock, and the temperatures.
 */
@Composable
fun RunPanel(
    copy: PanelCopy,
    tempC: Double?,
    startTempC: Double,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(start = Size.bottomSide, end = Size.bottomSide, top = Size.bottomTop),
    ) {
        Row(
            Modifier.fillMaxWidth().seamBelow(scheme.outlineVariant).padding(bottom = Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                copy.header,
                style = MuninnType.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(copy.target, style = MuninnType.caption, color = scheme.onSurfaceVariant)
        }
        // The clock sits right under the splits; the space left over falls below the caption.
        Column(Modifier.weight(1f)) {
            FadingColumn(Modifier.weight(1f, fill = false).padding(top = Space.sm)) { RunList(copy.lines, live = true) }
            Text(
                tightPunctuation(copy.clock),
                style = MuninnType.liveTimer,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(TIMER_MIN, MuninnType.liveTimer.fontSize, TIMER_STEP),
                modifier = Modifier.fillMaxWidth().padding(top = Space.xl),
            )
            Text(
                copy.caption,
                style = MuninnType.body,
                color = LocalSplitsColors.current.textSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = Space.md),
            )
        }
        StatusLine(copy.status, temps(stringResource(R.string.temps_line), tempC, startTempC))
    }
}
