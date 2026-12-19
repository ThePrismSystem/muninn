package io.github.theprismsystem.muninn.bench

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** The adrenotools package description. Only libraryName matters to the load check. */
@Serializable
data class DriverMeta(
    val name: String? = null,
    val vendor: String? = null,
    val driverVersion: String? = null,
    /** What the package claims it needs. Not trusted: the load check decides. */
    val minApi: Int? = null,
    val libraryName: String,
)

sealed interface UnpackResult {
    data class Unpacked(
        val meta: DriverMeta,
    ) : UnpackResult

    data class Failed(
        val reason: String,
    ) : UnpackResult
}

@Serializable
private data class RawMeta(
    val name: String? = null,
    val vendor: String? = null,
    val driverVersion: String? = null,
    val minApi: Int? = null,
    val libraryName: String? = null,
)

private const val META = "meta.json"
private val metaJson = Json { ignoreUnknownKeys = true }

/**
 * Unpacks a package zip into a fresh folder. meta.json sits at the zip's root, or in the one
 * folder every file sits in, which is then dropped. Refuses entries that point outside the
 * folder and zips that unpack past maxBytes. Leaves no folder behind when it fails.
 */
fun unpack(
    zip: File,
    into: File,
    maxBytes: Long,
): UnpackResult {
    into.deleteRecursively()
    val result =
        try {
            ZipFile(zip).use { extract(it, into, maxBytes) }
            UnpackResult.Unpacked(readMeta(into))
        } catch (refused: Refused) {
            UnpackResult.Failed(refused.reason)
        } catch (error: IOException) {
            UnpackResult.Failed("the zip doesn't open: ${error.message}")
        }
    if (result is UnpackResult.Failed) into.deleteRecursively()
    return result
}

private fun extract(
    zip: ZipFile,
    into: File,
    maxBytes: Long,
) {
    val entries = zip.entries().toList().filterNot { it.isDirectory }
    if (entries.any { escapes(it.name) }) throw Refused("a file in the zip points outside its folder")
    val prefix = prefixOf(entries.map { it.name }) ?: throw Refused("the zip has no meta.json")
    val tooLarge = "the zip unpacks to more than ${limitText(maxBytes)}"
    var total = 0L
    for (entry in entries) {
        val target = into.resolve(entry.name.removePrefix(prefix))
        target.parentFile?.mkdirs()
        total +=
            zip.getInputStream(entry).use { input ->
                target.outputStream().use { output -> copyLimited(input, output, maxBytes - total, tooLarge) }
            }
    }
}

private fun escapes(name: String): Boolean =
    name.startsWith("/") || name.startsWith("\\") || ".." in name.split('/', '\\')

/** "" when meta.json is at the root, "folder/" when every file sits in that one folder with it. */
private fun prefixOf(names: List<String>): String? {
    val folder = names.firstOrNull()?.substringBefore('/', "").orEmpty()
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    return when {
        META in names -> ""
        prefix.isNotEmpty() && names.all { it.startsWith(prefix) } && "$prefix$META" in names -> prefix
        else -> null
    }
}

private fun readMeta(into: File): DriverMeta {
    val raw = parseMeta(into.resolve(META))
    val library = raw?.libraryName?.takeIf { it.isNotBlank() }
    if (raw == null || library == null || !into.resolve(library).isFile) {
        throw Refused(
            when {
                raw == null -> "meta.json doesn't parse"
                library == null -> "meta.json names no library"
                else -> "meta.json names $library, which the zip doesn't have"
            },
        )
    }
    return DriverMeta(raw.name, raw.vendor, raw.driverVersion, raw.minApi, library)
}

private fun parseMeta(file: File): RawMeta? =
    try {
        metaJson.decodeFromString<RawMeta>(file.readText())
    } catch (_: IllegalArgumentException) {
        // SerializationException is one of these.
        null
    }
