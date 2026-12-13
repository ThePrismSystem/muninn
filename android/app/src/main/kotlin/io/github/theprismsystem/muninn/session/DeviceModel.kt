package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.app.detectGroup
import io.github.theprismsystem.muninn.data.ThorModel
import kotlin.math.abs

private const val BYTES_PER_GB = 1e9
private const val LABEL_MAX = 100
private val DRIVER_BUILD = Regex("""V@[0-9.]+""")

/** The Thor model: the chip picks the GPU group, and the memory picks the model in it. */
fun detectModel(
    socModel: String,
    totalMemBytes: Long,
    models: List<ThorModel>,
): ThorModel? {
    val group = detectGroup(socModel) ?: return null
    val gb = totalMemBytes / BYTES_PER_GB
    return models.filter { it.gpuGroup == group }.minByOrNull { abs(it.ramGb - gb) }
}

private fun isInvisible(char: Char): Boolean =
    Character.getType(char).let { it == Character.CONTROL.toInt() || it == Character.FORMAT.toInt() }

/** Text read from the device, made to pass the schema's label rule so the API keeps it. */
fun publishable(text: String): String =
    text
        .filterNot(::isInvisible)
        .trim()
        .take(LABEL_MAX)
        .trim()
        .ifEmpty { "unknown" }

/**
 * The stock driver's version from GL_VERSION: Adreno's driver build, such as "V@0762.10",
 * when it has one, else the whole string made safe to publish.
 */
fun stockDriverVersion(glVersion: String): String = DRIVER_BUILD.find(glVersion)?.value ?: publishable(glVersion)
