package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.data.AtomicFiles
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

private const val FILE = "identity.json"

@Serializable
private data class Stored(
    val deviceKey: String,
)

/** The device key the API gave this install: a keyed hash, never the Android ID itself. */
class Identity(
    dir: File,
) {
    private val files = AtomicFiles(dir)

    fun deviceKey(): String? =
        files.read(FILE)?.let { text ->
            runCatching { Json.decodeFromString(Stored.serializer(), text).deviceKey }.getOrNull()
        }

    fun save(deviceKey: String) = files.replace(FILE, Json.encodeToString(Stored.serializer(), Stored(deviceKey)))

    fun clear() = files.delete(FILE)
}
