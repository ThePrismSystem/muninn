package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerKind
import java.text.Normalizer
import java.util.Locale

// Ported from site/src/lib/names.ts. Anything the catalog no longer has shows its id.

data class DriverName(
    val label: String,
    val short: String,
    val releaseUrl: String?,
    val repository: String?,
)

data class PlayerName(
    val name: String,
    val kind: PlayerKind?,
)

/** The Thor's built-in driver, the reference every lead is measured against. */
internal const val STOCK = "stock"
private const val MODEL_PREFIX = "Thor "

/** A driver id's source and release. */
data class DriverIdParts(
    val source: String,
    val release: String,
)

/** Null for stock, and an empty release for a bare source id: driverIdParts in shared/src/runs/schema.ts. */
fun driverIdParts(id: String): DriverIdParts? =
    if (id ==
        STOCK
    ) {
        null
    } else {
        DriverIdParts(id.substringBefore('@'), id.substringAfter('@', missingDelimiterValue = ""))
    }

/** "stock", or "<source>@<release>" named by its source and linked to its release. */
fun Catalog.driverName(driver: String): DriverName {
    val (sourceId, release) = driverIdParts(driver) ?: DriverIdParts(driver, "")
    val source = driverSources.find { it.id == sourceId }
    return when {
        driver == STOCK -> DriverName("Stock", "Stock", null, null)
        source == null -> DriverName(driver, sourceId, null, null)
        else ->
            DriverName(
                label = if (release.isEmpty()) source.name else "${source.name} $release",
                short = source.name,
                releaseUrl =
                    releases[source.id]?.find { it.tag == release }?.url
                        ?: "https://github.com/${source.repository}/releases",
                repository = source.repository,
            )
    }
}

fun Catalog.consoleName(id: String): String = consoles.find { it.id == id }?.name ?: id

fun Catalog.playerOf(id: String): PlayerName =
    players.find { it.id == id }?.let { PlayerName(it.name, it.kind) } ?: PlayerName(id, null)

fun Catalog.gameTitle(
    console: String,
    id: String,
): String = gameTitles[console to id] ?: id

/** The group's Thor models, such as "Thor Base, Pro, Max". */
fun Catalog.groupLabel(group: GpuGroup): String {
    val names = thorModels.filter { it.gpuGroup == group }.map { it.name }
    return when {
        names.isEmpty() -> group.id
        names.all { it.startsWith(MODEL_PREFIX) } ->
            MODEL_PREFIX +
                names.joinToString(", ") { it.removePrefix(MODEL_PREFIX) }
        else -> names.joinToString(", ")
    }
}

/** "Adreno 740 · Thor Base, Pro, Max": the GPU and the models that share it. */
fun groupLine(
    catalog: Catalog,
    group: GpuGroup,
): String = "${catalog.gpuName(group)} · ${catalog.groupLabel(group)}"

/** The group's GPU, such as "Adreno 740". */
fun Catalog.gpuName(group: GpuGroup): String = thorModels.find { it.gpuGroup == group }?.gpu ?: group.id

/** A driver source's GPU family as people write it: "adreno-8xx" is "Adreno 8xx". */
fun familyName(id: String): String =
    id.split('-').joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }

private val MARKS = Regex("\\p{M}+")

/** A title's letters, without accents or case: "Café" reads as "cafe". */
private fun titleKey(title: String): String =
    Normalizer.normalize(title, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

/** Game titles by their letters, ignoring accents and case, then as written: compareTitles in names.ts. */
val TITLE_ORDER: Comparator<String> = compareBy<String> { titleKey(it) }.thenBy { it }
