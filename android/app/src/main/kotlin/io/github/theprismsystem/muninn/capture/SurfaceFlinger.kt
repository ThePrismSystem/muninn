package io.github.theprismsystem.muninn.capture

private const val NS_PER_SECOND = 1_000_000_000L
private const val ROW_COLUMNS = 3
private const val PRESENT_COLUMN = 1

/**
 * One layer's `dumpsys SurfaceFlinger --latency` output: the refresh period and the actual
 * present times of its recent frames, oldest first, in nanoseconds of `CLOCK_MONOTONIC`.
 * [full] means every slot of SurfaceFlinger's frame history held a frame, so older frames
 * may have dropped out of it.
 */
data class Latency(
    val refreshPeriodNs: Long,
    val presentsNs: List<Long>,
    val full: Boolean,
)

/**
 * Reads `--latency` output: the refresh period, then one row per frame slot of desired
 * present, actual present and frame ready. Empty slots are `0 0 0`; a frame whose present
 * fence hasn't signalled yet shows `Long.MAX_VALUE`, and a later poll picks it up. Null when
 * the output doesn't start with the period.
 */
fun parseLatency(dump: String): Latency? {
    val lines = dump.lines().map(String::trim).filter(String::isNotEmpty)
    val period = lines.firstOrNull()?.toLongOrNull() ?: return null
    val rows =
        lines.drop(1).mapNotNull { line ->
            line
                .split(Regex("\\s+"))
                .map { it.toLongOrNull() }
                .takeIf { columns -> columns.size == ROW_COLUMNS && columns.none { it == null } }
                ?.filterNotNull()
        }
    val presents = rows.map { it[PRESENT_COLUMN] }.filter { it > 0 && it < Long.MAX_VALUE }.sorted()
    return Latency(period, presents, full = rows.isNotEmpty() && rows.none { row -> row.all { it == 0L } })
}

private val notAFrameLayer =
    listOf<(String) -> Boolean>(
        { it.startsWith("ActivityRecord") },
        { it.startsWith("Background for ") },
        { it.startsWith("Bounds for ") },
        { "ActivityRecordInputSink" in it },
        { "animation-leash" in it },
    )

/**
 * The layers in `dumpsys SurfaceFlinger --list` output that belong to one of [packages] and
 * can hold its frames. A layer belongs to a package when its name has `<package>/` with no
 * longer package name around it. Names the shell service would refuse to ask about, such as
 * one with a tab, are left out.
 */
fun candidateLayers(
    list: String,
    packages: List<String>,
): List<String> {
    val owners = packages.map { Regex("(?<![\\w.])${Regex.escape(it)}/") }
    return list
        .lines()
        .map(String::trim)
        .filter { line ->
            notAFrameLayer.none { it(line) } &&
                owners.any { it.containsMatchIn(line) } &&
                allowedCommand(latencyCommand(line))
        }
}

/** One layer's `--latency` answer and when it came, on the clock SurfaceFlinger stamps frames with. */
data class LayerPoll(
    val latency: Latency,
    val atNs: Long,
)

/**
 * The layer with the most frames presented in the second before its own poll, or null when
 * none drew. Each layer is polled in turn, so a slow shell would otherwise shorten the window
 * of the layers polled first.
 */
fun busiestLayer(polls: Map<String, LayerPoll>): String? =
    polls
        .mapValues { (_, poll) -> poll.latency.presentsNs.count { it > poll.atNs - NS_PER_SECOND } }
        .filterValues { it > 0 }
        .maxByOrNull { it.value }
        ?.key
