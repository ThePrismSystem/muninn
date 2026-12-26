package io.github.theprismsystem.muninn.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Mirrors publishedCatalogSchema in shared/src/catalog/schema.ts.

/** The catalog as the nightly job publishes it, with each driver source's releases. */
@Serializable
data class Catalog(
    val generatedAt: String,
    val consoles: List<ConsoleEntry>,
    val players: List<PlayerEntry>,
    val driverSources: List<DriverSource>,
    @Serializable(with = KnownThorModels::class)
    val thorModels: List<ThorModel>,
    val games: List<CatalogGame>,
    /** Each driver source's releases, keyed by source id. */
    val releases: Map<String, List<Release>>,
) {
    /** Titles by console and id, since a game id is unique only within its console. */
    internal val gameTitles: Map<Pair<String, String>, String> by lazy {
        games.associate { (it.console to it.id) to it.title }
    }
}

@Serializable
data class ConsoleEntry(
    val id: String,
    val name: String,
)

@Serializable
enum class PlayerKind {
    @SerialName("emulator")
    EMULATOR,

    @SerialName("native-port")
    NATIVE_PORT,
}

/** Anything that runs a game: an emulator or a native port. */
@Serializable
data class PlayerEntry(
    val id: String,
    val name: String,
    /** Null for a kind added after this version, which then shows no type label. */
    val kind: PlayerKind? = null,
    val consoles: List<String>,
    val packages: List<String>,
    val renderers: List<String>,
    val customDrivers: CustomDrivers?,
)

/** How to switch drivers inside a player. */
@Serializable
data class CustomDrivers(
    val steps: List<String>,
    val writtenFor: String,
)

/** A GitHub repository that publishes drivers, and the GPU families it builds for. */
@Serializable
data class DriverSource(
    val id: String,
    val name: String,
    val repository: String,
    val gpuFamilies: List<String>,
)

@Serializable
data class ThorModel(
    val id: String,
    val name: String,
    val soc: String,
    val gpu: String,
    val gpuGroup: GpuGroup,
    val ramGb: Int,
)

/** A game on one console. */
@Serializable
data class CatalogGame(
    val id: String,
    val title: String,
    val console: String,
)

/** A driver release found on GitHub. */
@Serializable
data class Release(
    val tag: String,
    val name: String,
    val publishedAt: String,
    val prerelease: Boolean,
    val url: String,
)
