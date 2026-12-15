package io.github.theprismsystem.muninn.capture

// Mirrors shared/src/scoring/metrics.ts; shared/fixtures/recorded-metrics.json pins the two together.

private const val NS_PER_SECOND = 1e9
private const val LOW_PERCENT = 1.0
private const val PERCENT = 100.0
private const val STUTTER_FACTOR = 2.0

data class RecordedMetrics(
    val averageFps: Double,
    val onePercentLowFps: Double,
    val stutters: Int,
    val durationS: Double,
)

/**
 * Turns a capture's frame present times (nanoseconds from the start) into its metrics, as
 * scoring does. The 1% low is the frame rate the slowest 1% of the capture's time ran at.
 * Repeated timestamps count as one frame. Null with fewer than two distinct frame times.
 */
fun recordedMetrics(
    frameTimesNs: List<Long>,
    targetFps: Double,
): RecordedMetrics? {
    val intervals = LongArray(maxOf(frameTimesNs.size - 1, 0))
    var count = 0
    var spanNs = 0L
    var stutters = 0
    var previous: Long? = null
    for (time in frameTimesNs) {
        if (previous != null && time > previous) {
            val gap = time - previous
            intervals[count] = gap
            count += 1
            spanNs += gap
            if (gap * targetFps > STUTTER_FACTOR * NS_PER_SECOND) stutters += 1
        }
        previous = time
    }
    if (count == 0) return null

    val ascending = intervals.copyOf(count).apply { sort() }
    var covered = 0L
    var lowInterval = 0L
    for (index in count - 1 downTo 0) {
        lowInterval = ascending[index]
        covered += lowInterval
        if (covered * PERCENT >= spanNs * LOW_PERCENT) break
    }

    val durationS = spanNs / NS_PER_SECOND
    return RecordedMetrics(
        averageFps = count / durationS,
        onePercentLowFps = NS_PER_SECOND / lowInterval,
        stutters = stutters,
        durationS = durationS,
    )
}
