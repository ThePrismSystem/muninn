package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.app.AppState
import io.github.theprismsystem.muninn.app.CaptureProbe
import io.github.theprismsystem.muninn.app.DebugLine
import io.github.theprismsystem.muninn.app.DebugSection
import io.github.theprismsystem.muninn.app.SessionState
import io.github.theprismsystem.muninn.app.benchmarkLines
import io.github.theprismsystem.muninn.app.debugSections
import io.github.theprismsystem.muninn.app.reportText
import io.github.theprismsystem.muninn.app.withDriverPackages
import io.github.theprismsystem.muninn.app.withSceneBenchmark
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.benchmark.BenchStatus
import io.github.theprismsystem.muninn.benchmark.BenchmarkPlan
import io.github.theprismsystem.muninn.benchmark.BenchmarkState
import io.github.theprismsystem.muninn.benchmark.benchmarkPlan
import io.github.theprismsystem.muninn.benchmark.newestPackages
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.device.AppReport
import io.github.theprismsystem.muninn.device.BuildReport
import io.github.theprismsystem.muninn.device.DeviceReport
import io.github.theprismsystem.muninn.ui.components.FadingColumn
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.components.TitleRow
import io.github.theprismsystem.muninn.ui.components.TonalButton
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private val LabelWidth = 200.dp

/** What Debug info needs from the activity. Release builds have none, so they never show it. */
class DebugTools(
    val build: BuildReport,
    val readDevice: () -> DeviceReport,
    /** Checks Shizuku and captures each installed player for a moment. */
    val probeCapture: suspend (Catalog?, List<AppReport>) -> CaptureProbe,
    val copy: (String) -> Unit,
    val share: (String) -> Unit,
    /** Muninn Bench, which load-checks driver packages. */
    val bench: BenchTools? = null,
)

/**
 * Muninn Bench's state, and a call that asks it to load-check packages; the scene benchmark's
 * state and the calls that start and stop it.
 */
class BenchTools(
    val status: StateFlow<BenchStatus>,
    val check: (List<PackageRef>) -> Unit,
    val benchmark: StateFlow<BenchmarkState>,
    /** Starts a run of the plan Debug info shows, made from Record's setup. */
    val startBenchmark: (BenchmarkPlan) -> Unit,
    val stopBenchmark: () -> Unit,
    /** Android lets Muninn start each visit from behind it only with this permission. */
    val canDrawOverApps: () -> Boolean,
)

/** Debug builds only: the device, detection and catalog facts, read once when the screen opens. */
@Composable
fun DebugScreen(
    tools: DebugTools,
    state: AppState,
    sessions: SessionState,
) {
    // The report shows at once; Frame capture fills in when the probe ends.
    val read by produceState<Pair<DeviceReport, CaptureProbe?>?>(null) {
        withContext(Dispatchers.IO) {
            val device = tools.readDevice()
            value = device to null
            value = device to tools.probeCapture(sessions.data?.catalog, device.apps)
        }
    }
    // Driver packages follows each report Muninn Bench sends while it checks.
    val bench =
        tools.bench
            ?.status
            ?.collectAsStateWithLifecycle()
            ?.value
    // Scene benchmark follows each visit of a run as it goes.
    val benchmark =
        tools.bench
            ?.benchmark
            ?.collectAsStateWithLifecycle()
            ?.value
    // The benchmark draws the way the player picked in Record would, for its game.
    val plan =
        remember(sessions.setup, sessions.data?.catalog) { benchmarkPlan(sessions.setup, sessions.data?.catalog) }
    val sections =
        remember(read, bench, benchmark, state, sessions, plan) {
            read?.let { (device, capture) ->
                val report = withDriverPackages(debugSections(tools.build, device, state, sessions, capture), bench)
                withSceneBenchmark(report, tools.bench?.let { benchmarkLines(benchmark, it.canDrawOverApps(), plan) })
            }
        }
    // The packages come from the live catalog, the one Record runs on.
    val catalog = sessions.data?.catalog
    DebugView(
        sections,
        onCopy = { sections?.let { tools.copy(reportText(it)) } },
        onShare = { sections?.let { tools.share(reportText(it)) } },
        onCheckDrivers =
            tools.bench?.let { bench ->
                { catalog?.let { bench.check(newestPackages(it, state.group)) } }
            },
        benchmarkRunning = benchmark?.running == true,
        onBenchmark =
            tools.bench?.let { bench ->
                { if (benchmark?.running == true) bench.stopBenchmark() else bench.startBenchmark(plan) }
            },
    )
}

@Composable
private fun DebugView(
    sections: List<DebugSection>?,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onCheckDrivers: (() -> Unit)?,
    benchmarkRunning: Boolean,
    onBenchmark: (() -> Unit)?,
) {
    val first = remember { FocusRequester() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        TitleRow(stringResource(R.string.debug_info), context = stringResource(R.string.debug_context)) {
            TonalButton(stringResource(R.string.copy), onClick = onCopy, modifier = Modifier.focusRequester(first))
            TonalButton(stringResource(R.string.share), onClick = onShare)
            onCheckDrivers?.let { TonalButton(stringResource(R.string.check_drivers), onClick = it) }
            onBenchmark?.let {
                TonalButton(
                    stringResource(if (benchmarkRunning) R.string.stop_benchmark else R.string.benchmark),
                    onClick = it,
                )
            }
        }
        if (sections == null) {
            Text(
                stringResource(R.string.debug_reading),
                style = MuninnType.body,
                color = muted,
                modifier = Modifier.padding(top = Space.lg),
            )
        } else {
            FadingColumn(Modifier.fillMaxWidth()) {
                sections.forEach { section ->
                    Text(
                        section.title,
                        style = MuninnType.title,
                        modifier = Modifier.padding(top = Space.lg, bottom = Space.xs).semantics { heading() },
                    )
                    section.lines.forEach { DebugRow(it) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

/** A label and its value. Rows take focus only so the D-pad can scroll the report. */
@Composable
private fun DebugRow(line: DebugLine) {
    SplitRowFrame(onClick = {}, Modifier.fillMaxWidth().heightIn(min = Size.compactRow), vertical = Space.xs) {
        Text(
            line.label,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(LabelWidth).padding(end = Space.md),
        )
        Text(
            line.value,
            style = if (line.mono) MuninnType.dataSmall else MuninnType.label,
            modifier = Modifier.weight(1f),
        )
    }
}
