package io.github.theprismsystem.muninn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.METHOD_URL
import io.github.theprismsystem.muninn.results.Readout
import io.github.theprismsystem.muninn.results.RunnerUp
import io.github.theprismsystem.muninn.results.Trend
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.Motion
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/**
 * The comp pulls the mono point in by 0.2 em on each side, so the readout reads as one number. Android
 * spaces half a glyph's letter spacing on each side of it, so the point alone takes twice the comp's
 * 0.24 em (its margin plus the readout's own tracking), less the neighbours' half of that tracking.
 */
private val PointTracking = (-0.44).em
private const val SETTLE_FROM = 0.4f
private val READOUT_MIN = 28.sp
private val READOUT_STEP = 2.sp

/**
 * The right column of a results screen: the answer, its number in gold when it is a
 * driver's lead, what backs it, where to get it, the next best driver, and the method.
 */
@Composable
fun ReadoutColumn(
    readout: Readout,
    openLink: (String) -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val soft = LocalSplitsColors.current.textSoft
    Column(
        modifier
            .width(width)
            .fillMaxHeight()
            .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(0f, size.height), Size.seam.toPx()) }
            .padding(start = Space.lg, top = Space.titleGap),
    ) {
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f)) {
            Column(Modifier.verticalScroll(scroll)) { ReadoutBody(readout, openLink) }
            // Fades to the ground while more of the readout lies below, so it never ends mid-line unseen.
            if (scroll.canScrollForward) {
                val ground = MaterialTheme.colorScheme.background
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(Size.fade)
                        .background(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground))),
                )
            }
        }
        TextLink(
            stringResource(R.string.how_scores_work),
            onClick = { openLink(METHOD_URL) },
            modifier = Modifier.padding(top = Space.md, bottom = Space.playerRowPadding),
        )
    }
}

/** The answer and what backs it, which scrolls when a large font size runs it past the column. */
@Composable
private fun ReadoutBody(
    readout: Readout,
    openLink: (String) -> Unit,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val soft = LocalSplitsColors.current.textSoft
    Column {
        Text(readout.title, style = MuninnType.title)
        readout.delta?.let { ReadoutNumber(it.text, readout.best, readout.title) }
        Text(
            readout.sentence,
            style = MuninnType.body,
            color = soft,
            modifier = Modifier.padding(top = Space.readoutGap),
        )
        readout.source?.let { source ->
            TextLink(
                stringResource(R.string.get_it_from, source.repository),
                onClick = { openLink(source.url) },
                modifier = Modifier.padding(top = Space.sm),
            )
        }
        readout.runnerUp?.let { runnerUp ->
            Column(
                Modifier
                    .padding(top = Space.runnerUpGap)
                    .fillMaxWidth()
                    .drawBehind { drawLine(seam, Offset(0f, 0f), Offset(size.width, 0f), Size.seam.toPx()) }
                    .padding(top = Space.md),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                RunnerUpLine(runnerUp)
                runnerUp.flag?.let { GlitchFlag(it) }
            }
        }
    }
}

/** The answer's number at readout size, settling into place over 300 ms when the answer changes. */
@Composable
private fun ReadoutNumber(
    text: String,
    best: Boolean,
    key: String,
) {
    val settle = remember(key) { Animatable(SETTLE_FROM) }
    LaunchedEffect(key) { settle.animateTo(1f, tween(Motion.SETTLE_MS, easing = FastOutSlowInEasing)) }
    val point = text.indexOf('.')
    val tightened =
        buildAnnotatedString {
            if (point >= 0) {
                append(text.substring(0, point))
                withStyle(SpanStyle(letterSpacing = PointTracking)) { append(".") }
                append(text.substring(point + 1))
            } else {
                append(text)
            }
        }
    // A lead past 100% or a large font size would clip the readout; it steps down to fit instead.
    Text(
        tightened,
        style = MuninnType.readout,
        color = if (best) LocalSplitsColors.current.best else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        autoSize =
            TextAutoSize.StepBased(
                minFontSize = READOUT_MIN,
                maxFontSize = MuninnType.readout.fontSize,
                stepSize = READOUT_STEP,
            ),
        modifier =
            Modifier.padding(top = Space.readoutGap).graphicsLayer {
                alpha = settle.value
                translationY = (1f - settle.value) * Space.readoutGap.toPx()
            },
    )
}

private const val TRIANGLE = "triangle"
private val TRIANGLE_SIZE = 10.sp

/** "Next best: name, +9.0%" as one sentence, the delta in mono with its triangle, wrapping as text does. */
@Composable
private fun RunnerUpLine(runnerUp: RunnerUp) {
    val delta = runnerUp.delta
    val color = deltaColor(delta)
    val line =
        buildAnnotatedString {
            append(stringResource(R.string.next_best, runnerUp.label))
            append(" ")
            if (delta.trend != Trend.EVEN) {
                // The sign already says which way it goes, so the triangle reads as a space.
                appendInlineContent(TRIANGLE, " ")
                append("\u202F")
            }
            withStyle(
                SpanStyle(fontFamily = MuninnType.delta.fontFamily, fontWeight = FontWeight.Bold, color = color),
            ) {
                append(delta.text)
            }
        }
    val triangle =
        InlineTextContent(Placeholder(TRIANGLE_SIZE, TRIANGLE_SIZE, PlaceholderVerticalAlign.TextCenter)) {
            Icon(
                if (delta.trend == Trend.AHEAD) MuninnIcons.up else MuninnIcons.down,
                contentDescription = null,
                tint = color,
                modifier = Modifier.fillMaxSize(),
            )
        }
    Text(
        line,
        style = MuninnType.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        inlineContent = mapOf(TRIANGLE to triangle),
    )
}
