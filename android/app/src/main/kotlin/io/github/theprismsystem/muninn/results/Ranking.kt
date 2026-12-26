package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.DriverStanding
import io.github.theprismsystem.muninn.data.DriverSummary
import io.github.theprismsystem.muninn.data.GameDriverResult
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.ResultsData

// The ranking rules the player, game and home views share, ported from site/src/lib/view.ts.

internal const val ROW_DIGITS = 1
internal const val CELL_DIGITS = 0

/** Custom drivers only apply to Vulkan, so every result is a Vulkan result. */
internal const val RENDERER = "Vulkan"

/** The lead over stock of a ranked driver, or null. The dataset's schema gives every ranked driver one; the
 *  app reads the file without that schema, so this is where its ranked drivers get their lead. */
internal val DriverStanding.rankedLead: Double?
    get() = percent?.takeIf { ranked }

internal val DriverStanding.isStock: Boolean
    get() = driver == STOCK

/** A recommendation with its lead, which scoring only ever makes for a ranked driver. */
internal data class Recommended(
    val summary: DriverSummary,
    val lead: Double,
)

internal fun recommendedSummary(
    result: PlayerResult,
    driver: String,
): Recommended {
    val summary = result.drivers.find { it.driver == driver }
    val lead = summary?.rankedLead
    check(summary != null && lead != null) {
        "${result.player} on ${result.gpuGroup.id} recommends $driver, which isn't among its ranked drivers"
    }
    return Recommended(summary, lead)
}

/** Ranked drivers with the recommendation first, then by lead, highest first. */
internal fun <T : DriverStanding> rankedOrder(
    drivers: List<T>,
    first: String?,
): List<Pair<T, Double>> =
    drivers
        .mapNotNull { entry -> entry.rankedLead?.let { entry to it } }
        .sortedWith(
            compareBy<Pair<T, Double>> { (entry, _) -> if (entry.driver == first) 0 else 1 }
                .thenByDescending { (entry, lead) -> if (entry.isStock) 0.0 else lead },
        )

/** The most devices behind one driver in a single game: ranking is game by game, so a
 *  driver's devices across all games together can't rank it. */
internal fun gameDevices(
    result: PlayerResult,
    driver: String,
): Int =
    result.games
        .flatMap { game -> game.drivers.filter { it.driver == driver } }
        .maxOfOrNull { it.devices } ?: 0

internal fun customDevices(result: PlayerResult): Int =
    result.drivers
        .filter { !it.isStock && it.forThisGpu }
        .maxOfOrNull { gameDevices(result, it.driver) } ?: 0

/** Where a listed driver stands when it isn't ranked: the families it is built for, the
 *  devices it still needs, or neither. */
internal fun unrankedCaption(
    data: ResultsData,
    driver: DriverStanding,
    devices: Int,
): String {
    val minDevices = data.dataset.config.minDevices
    val families =
        data.catalog.driverSources
            .find { it.id == driverIdParts(driver.driver)?.source }
            ?.gpuFamilies
            ?.joinToString(" and ") { familyName(it) }
    return when {
        !driver.forThisGpu -> "built for ${families ?: "a different GPU"}, not ranked here"
        devices < minDevices -> "needs ${plural(minDevices - devices, "more device")}"
        else -> "not ranked yet"
    }
}

internal fun unrankedRows(
    data: ResultsData,
    drivers: List<DriverStanding>,
    devicesOf: (DriverStanding) -> Int = { it.devices },
): List<UnrankedRow> =
    drivers
        .filter { it.rankedLead == null && !it.isStock }
        .map { entry ->
            UnrankedRow(
                driver = entry.driver,
                label = data.catalog.driverName(entry.driver).label,
                caption = unrankedCaption(data, entry, devicesOf(entry)),
                delta = entry.percent?.let { formatDelta(it, ROW_DIGITS) },
                flag = glitchFlag(entry),
            )
        }

/** The best driver for one game: the ranked, unflagged lead that beats stock by the margin.
 *  A driver id, "stock" when no driver beats it, or "none" when nothing is ranked. */
internal fun gameBest(
    data: ResultsData,
    drivers: List<GameDriverResult>,
): String {
    val margin = data.dataset.config.recommendMargin
    val best =
        drivers
            .filter { !it.flagged && !it.isStock }
            .mapNotNull { entry -> entry.rankedLead?.takeIf { it >= margin }?.let { entry to it } }
            .maxByOrNull { (_, lead) -> lead }
            ?.first
    return when {
        best != null -> best.driver
        drivers.any { it.rankedLead != null } -> STOCK
        else -> NONE
    }
}

internal const val NONE = "none"

internal fun notRankedReadout(data: ResultsData): Readout =
    Readout(
        title = "Not ranked yet",
        delta = null,
        best = false,
        sentence = "Each driver needs ${plural(data.dataset.config.minDevices, "device")} before it's ranked.",
        source = null,
        runnerUp = null,
    )

internal fun sourceOf(name: DriverName): Source? =
    if (name.repository != null && name.releaseUrl != null) Source(name.repository, name.releaseUrl) else null

/** A driver's glitch flag: the games it breaks across a player's games, or this game. glitchFlag in view.ts. */
internal fun glitchFlag(driver: DriverStanding): String? =
    when (driver) {
        is GameDriverResult -> "Crashes or breaks this game".takeIf { driver.flagged }
        is DriverSummary ->
            driver.flaggedGames.size.takeIf { it > 0 }?.let {
                "Crashes or breaks ${plural(
                    it,
                    "game",
                )}"
            }
    }
