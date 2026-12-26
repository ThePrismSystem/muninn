package io.github.theprismsystem.muninn.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Mirrors shared/src/dataset/schema.ts field for field. The tests parse the site's fixtures
// with unknown keys as an error, so a field added there and missed here fails them.

/** The Thor GPU groups results are pooled by. */
@Serializable
enum class GpuGroup(
    val id: String,
) {
    @SerialName("adreno-740")
    ADRENO_740("adreno-740"),

    @SerialName("adreno-650")
    ADRENO_650("adreno-650"),
}

/** The GPU family a group's GPU belongs to, which decides the drivers built for it. */
val GpuGroup.family: String
    get() =
        when (this) {
            GpuGroup.ADRENO_740 -> "adreno-7xx"
            GpuGroup.ADRENO_650 -> "adreno-6xx"
        }

/** The scored results, published every night under CC BY 4.0. */
@Serializable
data class Dataset(
    val formatVersion: Int,
    val generatedAt: String,
    val license: String,
    val config: ScoringConfig,
    @Serializable(with = KnownResults::class)
    val results: List<PlayerResult>,
)

/** The settings the scoring used, with maintainer devices named by their pseudonyms. */
@Serializable
data class ScoringConfig(
    val runScoreWeights: RunScoreWeights,
    val recordedWeight: Double,
    val typedWeight: Double,
    val halfLifeDays: Double,
    val minDevices: Int,
    val glitchFlagDevices: Int,
    val recommendMargin: Double,
    val maintainerDevices: List<String>,
)

@Serializable
data class RunScoreWeights(
    val average: Double,
    val onePercentLow: Double,
)

/** One player's drivers on one console, for one GPU group. */
@Serializable
data class PlayerResult(
    val gpuGroup: GpuGroup,
    val console: String,
    val player: String,
    val recommendation: Recommendation,
    val drivers: List<DriverSummary>,
    val games: List<GameResult>,
)

@Serializable
sealed interface Recommendation {
    @Serializable
    @SerialName("driver")
    data class UseDriver(
        val driver: String,
    ) : Recommendation

    @Serializable
    @SerialName("stock")
    data object Stock : Recommendation

    @Serializable
    @SerialName("none")
    data object NotRanked : Recommendation
}

/** What a driver's standing against stock carries, across a player's games or in one game. */
sealed interface DriverStanding {
    /** "stock" or "<source>@<release>". */
    val driver: String

    /** Against stock: 0.12 means 12% faster. Null when not linked to stock. */
    val percent: Double?
    val ranked: Boolean
    val forThisGpu: Boolean
    val devices: Int
    val models: List<String>
    val maintainerTested: Boolean
    val unverified: Boolean
}

/** A driver across a player's games. Its percent is the geometric mean of its ranked games. */
@Serializable
data class DriverSummary(
    override val driver: String,
    override val percent: Double?,
    override val ranked: Boolean,
    override val forThisGpu: Boolean,
    override val devices: Int,
    override val models: List<String>,
    override val maintainerTested: Boolean,
    override val unverified: Boolean,
    val games: Int,
    val flaggedGames: List<String>,
) : DriverStanding

@Serializable
data class GameResult(
    val game: String,
    val drivers: List<GameDriverResult>,
    /** Null when no run finished without major glitches, and in data from before top runs. */
    @Serializable(with = KnownTopRun::class)
    val topRun: TopRun? = null,
)

/** How a top run looked. Scoring never picks one with major glitches or a crash. */
@Serializable
enum class TopRunGlitches {
    @SerialName("none")
    NONE,

    @SerialName("minor")
    MINOR,
}

/** Whether Muninn recorded a run or the owner typed it in. */
@Serializable
enum class RunEntry {
    @SerialName("recorded")
    RECORDED,

    @SerialName("typed")
    TYPED,
}

/**
 * A player's fastest run of one game and the settings its session used. The settings are text,
 * so one added later still shows; scoring publishes only the ones it knows. A glitch or entry
 * value added later leaves the top run out, as KnownTopRun does for anything it can't read.
 */
@Serializable
data class TopRun(
    val driver: String,
    val averageFps: Double,
    val onePercentLowFps: Double?,
    val stuttersPerMinute: Double?,
    val glitches: TopRunGlitches,
    val entry: RunEntry,
    val submittedAt: String,
    val thorModel: String,
    val targetFps: Double,
    val playerVersion: String?,
    val performanceMode: String?,
    val fanSetting: String?,
    /** Only with the Custom fan setting. */
    val fanSpeedPercent: Int?,
    val tuning: Tuning?,
)

/** The clock caps ClusterTune set for a run. A cap it couldn't read is null. */
@Serializable
data class Tuning(
    val profile: String?,
    /** Each CPU cluster's top clock, in core order. */
    val cpuMaxKhz: List<Long?>,
    val gpuMaxHz: Long?,
)

/** A driver in one game. */
@Serializable
data class GameDriverResult(
    override val driver: String,
    override val percent: Double?,
    override val ranked: Boolean,
    override val forThisGpu: Boolean,
    override val devices: Int,
    override val models: List<String>,
    override val maintainerTested: Boolean,
    override val unverified: Boolean,
    val flagged: Boolean,
    val minorGlitchDevices: Int,
    val averageFps: Double?,
    val onePercentLowFps: Double?,
    val stuttersPerMinute: Double?,
) : DriverStanding

/** The dataset with the catalog it names things from. */
data class ResultsData(
    val dataset: Dataset,
    val catalog: Catalog,
) {
    fun result(
        group: GpuGroup,
        console: String,
        player: String,
    ): PlayerResult? = dataset.results.find { it.gpuGroup == group && it.console == console && it.player == player }
}
