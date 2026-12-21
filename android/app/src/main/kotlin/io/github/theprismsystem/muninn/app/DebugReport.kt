package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.benchmark.BenchStatus
import io.github.theprismsystem.muninn.device.BuildReport
import io.github.theprismsystem.muninn.device.DeviceReport
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.driverChoices
import io.github.theprismsystem.muninn.submit.statusText

internal const val NONE = "None"

/** One line of the debug report. [mono] sets identifiers and numbers in the mono face. */
data class DebugLine(
    val label: String,
    val value: String,
    val mono: Boolean = true,
)

data class DebugSection(
    val title: String,
    val lines: List<DebugLine>,
)

/**
 * What the app reads from the device and the catalog, for a maintainer working out why it
 * behaves as it does on someone's Thor. Detection leads, since it decides what Record offers.
 * The Players and Catalog sections use the live catalog the Record tab runs on. Frame capture
 * says whether Shizuku can read each installed player's frames. Driver packages, there when
 * Muninn Bench is wired up, lists the drivers it has load-checked.
 */
fun debugSections(
    build: BuildReport,
    device: DeviceReport,
    app: AppState,
    sessions: SessionState,
    capture: CaptureProbe?,
): List<DebugSection> {
    val catalog = sessions.data?.catalog
    return listOf(
        DebugSection("Detection", detection(device, app, sessions)),
        DebugSection(FRAME_CAPTURE, captureLines(capture)),
        DebugSection("Thor settings", thorLines(sessions.thor)),
        DebugSection("Your games", gamesLines(sessions.played, catalog)),
        DebugSection("Device", deviceLines(device)),
        DebugSection("Players", playerLines(catalog, device.apps)),
        DebugSection("Launchable apps", appLines(device.apps)),
        DebugSection("Catalog", catalogLines(catalog)),
        DebugSection("Displays", displayLines(device)),
        DebugSection("Sessions", sessionLines(sessions)),
        DebugSection("App", buildLines(build, app)),
    )
}

private const val FRAME_CAPTURE = "Frame capture"
private const val DRIVER_PACKAGES = "Driver packages"

/** Adds Driver packages after Frame capture, when Muninn Bench is wired up. */
fun withDriverPackages(
    sections: List<DebugSection>,
    bench: BenchStatus?,
): List<DebugSection> =
    sections.flatMap { section ->
        if (bench != null && section.title == FRAME_CAPTURE) {
            listOf(section, DebugSection(DRIVER_PACKAGES, benchLines(bench)))
        } else {
            listOf(section)
        }
    }

/** Adds the Scene benchmark section after Driver packages, when there are [lines] for it. */
fun withSceneBenchmark(
    sections: List<DebugSection>,
    lines: List<DebugLine>?,
): List<DebugSection> =
    sections.flatMap { section ->
        if (lines != null && section.title == DRIVER_PACKAGES) {
            listOf(section, DebugSection("Scene benchmark", lines))
        } else {
            listOf(section)
        }
    }

/** The report as plain text, to paste into a message. */
fun reportText(sections: List<DebugSection>): String =
    "Muninn debug report\n\n" +
        sections.joinToString("\n") { section ->
            "## ${section.title}\n" + section.lines.joinToString("") { "${it.label}: ${it.value}\n" }
        }

internal fun counted(
    count: Int,
    word: String,
): String = "$count $word${if (count == 1) "" else "s"}"

private fun detection(
    device: DeviceReport,
    app: AppState,
    sessions: SessionState,
): List<DebugLine> {
    val chip = device.socOverride ?: device.socModel
    val group = detectGroup(chip)
    return listOf(
        DebugLine(
            "Chip",
            device.socOverride?.let { "$it, from debug.muninn.soc (the device says ${device.socModel})" } ?: chip,
        ),
        DebugLine("GPU group", group?.id ?: "None. $chip isn't a chip Muninn knows.", mono = group != null),
        DebugLine("Thor model", sessions.model?.name ?: NONE, mono = false),
        DebugLine("Drivers for this Thor", drivers(sessions), mono = false),
        DebugLine("Results GPU group", app.group.id),
    )
}

private fun drivers(sessions: SessionState): String {
    val catalog = sessions.data?.catalog
    val model = sessions.model
    return when {
        catalog == null -> "None, because the catalog hasn't loaded"
        model == null -> "None, because Muninn found no Thor model"
        else -> {
            val custom = driverChoices(catalog, model.gpuGroup).mapNotNull { it.ref as? CustomDriver }
            "${counted(custom.size, "release")} from ${counted(custom.map { it.source }.distinct().size, "source")}"
        }
    }
}

private fun sessionLines(sessions: SessionState): List<DebugLine> =
    listOf(DebugLine("In progress", sessions.session?.let(::progress) ?: NONE, mono = false)) +
        sessions.sent.map {
            val status = statusText(it.state, heldText(it.submission.app, sessions.data?.catalog))
            DebugLine("Sent", "$status (${it.submission.id})", mono = false)
        }

private fun progress(session: Session): String {
    val drivers = session.order.size
    return when (val step = session.step) {
        is Step.Switch -> "Driver ${step.index + 1} of $drivers, switching"
        is Step.Playing -> "Driver ${step.index + 1} of $drivers, playing"
        is Step.Edit -> "Changing the answers for driver ${step.index + 1} of $drivers"
        is Step.Captured -> "Driver ${step.index + 1} of $drivers, captured, waiting for an answer"
        Step.Done -> {
            val how = if (session.entry == Entry.RECORDED) "recorded" else "typed in"
            "Done, ${counted(session.runs.size, "run")} $how"
        }
    }
}

private fun buildLines(
    build: BuildReport,
    app: AppState,
): List<DebugLine> =
    listOf(
        DebugLine("Package", build.packageName),
        DebugLine("Version", "${build.version}, ${build.buildType}"),
        DebugLine("API", build.apiUrl),
        DebugLine("Data", build.dataUrl),
        DebugLine("Results", if (app.useSample) "Sample" else "Live", mono = false),
    )
