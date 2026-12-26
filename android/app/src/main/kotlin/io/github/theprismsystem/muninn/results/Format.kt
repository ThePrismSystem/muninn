package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.ResultsData
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

// Ported from site/src/lib/format.ts, so the app and the site print the same numbers. Dates and
// times are the one difference: a static page can't know its reader's zone, so the site prints
// UTC, and the app prints the device's zone.

enum class Trend { AHEAD, BEHIND, EVEN }

/** A lead over stock as signed text, with whether it is ahead, behind or even. */
data class Delta(
    val text: String,
    val trend: Trend,
)

private const val MINUS = "−"
private const val PERCENT = 100
internal const val NBSP = "\u00A0"

/** Month names from Locale.US whatever the device's language, as on the site. */
private val UPDATED = DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", Locale.US)
private val DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.US)

/** Rounds like JavaScript's toFixed: half up on the exact binary value, in plain digits. */
private fun fixed(
    value: Double,
    digits: Int,
): String = BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()

/** A lead over stock as signed text: +14.2%, −1.8% (a true minus), or 0.0% when even. */
fun formatDelta(
    fraction: Double,
    digits: Int,
): Delta {
    val scaled = fraction * PERCENT
    val magnitude = fixed(abs(scaled), digits)
    return when {
        BigDecimal(magnitude).signum() == 0 -> Delta("${fixed(0.0, digits)}%", Trend.EVEN)
        scaled > 0 -> Delta("+$magnitude%", Trend.AHEAD)
        else -> Delta("$MINUS$magnitude%", Trend.BEHIND)
    }
}

/** A measured number, or n/a when it wasn't measured. */
fun formatNumber(
    value: Double?,
    digits: Int,
): String = if (value == null) "n/a" else fixed(value, digits)

/** A moment in the device's zone, as "11 Dec 2026, 03:07". */
fun formatTime(
    instant: Instant,
    zone: ZoneId,
): String = UPDATED.format(instant.atZone(zone))

/** A day in the device's zone, as "11 Dec 2026". */
fun formatDate(
    instant: Instant,
    zone: ZoneId,
): String = DATE.format(instant.atZone(zone))

/** When the dataset was built, in the device's zone, as "updated 11 Dec 2026, 03:07". */
fun formatUpdated(
    generatedAt: String,
    zone: ZoneId,
): String = "updated ${formatTime(Instant.parse(generatedAt), zone)}"

/** The line under a comparison or a console's games: what the numbers are and when they were built. */
fun compareMeta(
    data: ResultsData,
    zone: ZoneId,
): String = "Average fps with each player's best driver · $RENDERER · ${formatUpdated(data.dataset.generatedAt, zone)}"

/** A count and its noun, "6 devices", joined by a no-break space so a line never splits them. */
fun plural(
    count: Int,
    word: String,
): String = "$count\u00A0$word${if (count == 1) "" else "s"}"

/** A fraction as a whole percent: 0.03 is 3%. */
fun percentText(fraction: Double): String = "${(fraction * PERCENT).roundToLong()}%"
