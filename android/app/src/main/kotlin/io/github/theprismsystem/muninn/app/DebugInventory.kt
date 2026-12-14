package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.device.AppReport
import io.github.theprismsystem.muninn.device.DeviceReport
import java.util.Locale

private const val BYTES_PER_GB = 1e9

internal fun deviceLines(device: DeviceReport): List<DebugLine> =
    listOf(
        DebugLine("Manufacturer", device.manufacturer),
        DebugLine("Model", device.model),
        DebugLine("Device", device.device),
        DebugLine("Hardware", device.hardware),
        DebugLine("Board", device.board),
        DebugLine("Chip", "${device.socManufacturer} ${device.socModel}"),
        DebugLine("Android", "Android ${device.android}, SDK ${device.sdk}"),
        DebugLine("Build", device.build),
        DebugLine("Memory", String.format(Locale.ROOT, "%.1f GB", device.memBytes / BYTES_PER_GB)),
        DebugLine("GL renderer", device.glRenderer),
        DebugLine("GL version", device.glVersion),
        DebugLine("Battery", "${device.batteryPercent}%, ${device.batteryTempC} °C"),
    )

/** Each catalog player, its packages, and whether one of them is installed. */
internal fun playerLines(
    catalog: Catalog?,
    apps: List<AppReport>,
): List<DebugLine> =
    catalog?.players?.map { player ->
        val packages = player.packages.joinToString(", ")
        val installed = apps.find { it.packageName in player.packages }
        DebugLine(player.name, installed?.let { "$packages, ${it.version} installed" } ?: "$packages, not installed")
    } ?: listOf(DebugLine(NONE, "The catalog hasn't loaded", mono = false))

internal fun appLines(apps: List<AppReport>): List<DebugLine> =
    apps
        .sortedBy { it.label.lowercase(Locale.ROOT) }
        .map { DebugLine(it.label, "${it.packageName}, ${it.version}") }
        .ifEmpty { listOf(DebugLine(NONE, "No app has a launcher entry Muninn can see", mono = false)) }

internal fun catalogLines(catalog: Catalog?): List<DebugLine> =
    if (catalog == null) {
        listOf(DebugLine("Generated", "Not loaded", mono = false))
    } else {
        listOf(
            DebugLine("Generated", catalog.generatedAt),
            DebugLine("Consoles", "${catalog.consoles.size}: ${catalog.consoles.joinToString(", ") { it.id }}"),
            DebugLine("Players", "${catalog.players.size}"),
            DebugLine("Games", "${catalog.games.size}"),
            DebugLine(
                "Thor models",
                catalog.thorModels.joinToString(", ") { "${it.id} ${it.gpuGroup.id} ${it.ramGb} GB" },
            ),
        ) +
            catalog.driverSources.map {
                DebugLine(it.name, counted(catalog.releases[it.id].orEmpty().size, "release"))
            }
    }

/** Each display, and which of them carries the top and the bottom screen. */
internal fun displayLines(device: DeviceReport): List<DebugLine> =
    device.displays.map { display ->
        val role =
            when (display.id) {
                device.ownDisplay -> ", top screen"
                device.bottomDisplay -> ", bottom screen"
                else -> ""
            }
        val presentation = if (display.presentation) ", presentation" else ""
        DebugLine("Display ${display.id}", "${display.width} x ${display.height}, ${display.dpi} dpi$presentation$role")
    } + DebugLine("Bottom screen", device.bottomDisplay?.let { "Display $it" } ?: NONE)
