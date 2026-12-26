package io.github.theprismsystem.muninn.capture

/**
 * Merges overlapping `--latency` polls into one capture of [durationNs] from [startNs]. Each
 * poll repeats most of the frames the last one saw, so a frame is kept once, by its actual
 * present time.
 */
class FrameRecorder(
    private val startNs: Long,
    private val durationNs: Long,
) {
    private val kept = mutableListOf<Long>()

    /**
     * Polls that fell behind: a full frame history whose oldest frame came after the last one
     * kept, so frames in between were never seen.
     */
    var gaps = 0
        private set

    fun add(latency: Latency) {
        val last = kept.lastOrNull()
        val oldest = latency.presentsNs.firstOrNull() ?: Long.MIN_VALUE
        if (latency.full && last != null && oldest > last) gaps += 1
        // Each frame goes after the last one kept, so a time repeated within one poll stays once.
        for (present in latency.presentsNs) {
            if (present > (kept.lastOrNull() ?: startNs) && present <= startNs + durationNs) kept += present
        }
    }

    /** The frames kept, in nanoseconds from the start of the capture. */
    fun frameTimesNs(): List<Long> = kept.map { it - startNs }
}
