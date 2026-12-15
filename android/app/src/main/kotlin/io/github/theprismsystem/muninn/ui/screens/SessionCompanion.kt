package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.RunLine
import io.github.theprismsystem.muninn.app.RunState
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.driverCount
import io.github.theprismsystem.muninn.app.runLines
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.formatNumber
import io.github.theprismsystem.muninn.results.playerOf
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.GlitchFlag
import io.github.theprismsystem.muninn.ui.components.animateFrame
import io.github.theprismsystem.muninn.ui.components.frame
import io.github.theprismsystem.muninn.ui.components.seamAbove
import io.github.theprismsystem.muninn.ui.components.seamBelow
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val RowShape = RoundedCornerShape(Radius.row)
private const val TEMP_DIGITS = 1

/**
 * The session's drivers in run order: finished ones with what they measured, the one up now in
 * focus blue. On the bottom screen ([live]) that one draws as the focused split.
 */
@Composable
internal fun RunList(
    lines: List<RunLine>,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    Column(modifier) {
        lines.forEach { line -> RunRow(line, live) }
    }
}

@Composable
private fun RunRow(
    line: RunLine,
    live: Boolean,
) {
    val colors = LocalSplitsColors.current
    val scheme = MaterialTheme.colorScheme
    val now = line.state == RunState.NOW
    val framed = now && live
    val frame = animateFrame(framed)
    val seam = scheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (live) Size.liveSplit else Size.compactRow)
            .seamBelow(seam, show = !framed)
            .frame(frame, RowShape)
            .padding(horizontal = if (live) Size.rowPadding else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Text(
            line.label,
            style = if (live) MuninnType.splitName else MuninnType.body,
            fontWeight = if (now || live) FontWeight.Bold else FontWeight.Normal,
            color = if (now && !live) colors.focus else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        when (line.state) {
            RunState.DONE -> Text(line.detail, style = MuninnType.dataSmall)
            RunState.CRASHED -> GlitchFlag(line.detail)
            RunState.NOW ->
                Text(line.detail, style = MuninnType.caption, color = if (live) colors.textOnFocus else colors.focus)
            RunState.LATER -> Text(line.detail, style = MuninnType.caption, color = scheme.onSurfaceVariant)
        }
    }
}

/** The bottom screen while Record is on top: the checklist during setup, the splits during a session. */
@Composable
fun SessionCompanion(
    state: SessionState,
    modifier: Modifier = Modifier,
) {
    val session = state.session
    val catalog = state.data?.catalog
    when {
        session != null && catalog != null -> LiveSplits(session, catalog, state.tempC, modifier)
        state.setupOpen -> BeforeYouStart(state, catalog, modifier)
        else ->
            Column(modifier, verticalArrangement = Arrangement.Center) {
                Text(
                    stringResource(R.string.record_bottom_note),
                    style = MuninnType.body,
                    color = LocalSplitsColors.current.textSoft,
                )
            }
    }
}

@Composable
private fun LiveSplits(
    session: Session,
    catalog: Catalog,
    tempC: Double?,
    modifier: Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Text(stringResource(R.string.this_session), style = MuninnType.title)
        FadingColumn(Modifier.weight(1f).padding(top = Space.md)) { RunList(runLines(session, catalog), live = true) }
        StatusLine(
            start = if (session.step == Step.Done) null else driverCount(session),
            end = temps(stringResource(R.string.temps_line), tempC, session.startTempC),
        )
    }
}

/** "36.1 °C, started at 33.8 °C", the numbers alone in mono. */
internal fun temps(
    template: String,
    now: Double?,
    start: Double,
): AnnotatedString {
    val mono = MuninnType.dataSmall.toSpanStyle()
    val values = listOf(formatNumber(now, TEMP_DIGITS), formatNumber(start, TEMP_DIGITS))
    val parts = template.split("%1\$s", "%2\$s")
    return buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            append(part)
            values.getOrNull(index)?.let { withStyle(mono) { append(it) } }
        }
    }
}

/** A 36 dp line with a top seam, pinned to the bottom of the bottom screen. */
@Composable
internal fun StatusLine(
    start: String?,
    end: AnnotatedString,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.legend)
            .seamAbove(seam),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(start.orEmpty(), style = MuninnType.caption, color = muted, modifier = Modifier.weight(1f))
        Text(end, style = MuninnType.caption, color = muted)
    }
}

@Composable
private fun BeforeYouStart(
    state: SessionState,
    catalog: Catalog?,
    modifier: Modifier,
) {
    val soft = LocalSplitsColors.current.textSoft
    FadingColumn(modifier.fillMaxSize()) {
        Text(stringResource(R.string.before_you_start), style = MuninnType.title)
        Spacer(Modifier.padding(top = Space.sm))
        val player = state.setup.player?.let { catalog?.playerOf(it)?.name }
        player?.let { name ->
            val version = state.installedVersion
            if (version != null) {
                CheckRow(
                    true,
                    stringResource(R.string.installed_line, name, version),
                    stringResource(R.string.loads_custom),
                )
            } else {
                CheckRow(false, stringResource(R.string.not_installed_line, name), null)
            }
        }
        state.batteryPercent?.let { percent ->
            CheckRow(
                true,
                stringResource(R.string.battery_line, percent),
                state.tempC?.let { "${formatNumber(it, TEMP_DIGITS)} °C" },
                mono = true,
            )
        }
        Text(
            stringResource(R.string.pick_a_spot),
            style = MuninnType.splitName,
            modifier = Modifier.padding(top = Space.xl),
        )
        Text(
            stringResource(
                if (state.setupEntry == Entry.TYPED) R.string.pick_a_spot_body else R.string.pick_a_spot_body_recorded,
            ),
            style = MuninnType.body,
            color = soft,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
}

@Composable
private fun CheckRow(
    ok: Boolean,
    text: String,
    detail: String?,
    mono: Boolean = false,
) {
    val seam = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.splitRow)
            .seamBelow(seam),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(
            if (ok) MuninnIcons.check else MuninnIcons.warning,
            contentDescription = null,
            tint = LocalSplitsColors.current.textSoft,
            modifier = Modifier.size(Size.flagIcon + Space.xs),
        )
        Text(text, style = MuninnType.body, modifier = Modifier.weight(1f))
        detail?.let { Text(it, style = if (mono) MuninnType.dataSmall else MuninnType.caption, color = muted) }
    }
}
