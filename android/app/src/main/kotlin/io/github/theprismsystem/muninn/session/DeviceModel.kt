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

/** The API's label rule works per code point, so emoji tag characters count as format characters. */
private val UNSENDABLE = setOf(Character.CONTROL, Character.FORMAT, Character.SURROGATE).map { it.toInt() }

/** [text] without control, format or unpaired surrogate code points. */
private fun sendable(text: String): String =
    buildString {
        text.codePoints().filter { Character.getType(it) !in UNSENDABLE }.forEach { appendCodePoint(it) }
    }

/** The first [max] UTF-16 units, as the label rule counts them, without splitting a surrogate pair. */
private fun takeUnits(
    text: String,
    max: Int,
): String =
    when {
        text.length <= max -> text
        Character.isHighSurrogate(text[max - 1]) -> text.substring(0, max - 1)
        else -> text.substring(0, max)
    }

/** Text read from the device, made to pass the schema's label rule so the API keeps it. */
fun publishable(text: String): String = takeUnits(sendable(text).trim(), LABEL_MAX).trim().ifEmpty { "unknown" }

/**
 * The stock driver's version from GL_VERSION: Adreno's driver build, such as "V@0762.10",
 * when it has one, else the whole string made safe to publish.
 */
fun stockDriverVersion(glVersion: String): String = DRIVER_BUILD.find(glVersion)?.value ?: publishable(glVersion)
