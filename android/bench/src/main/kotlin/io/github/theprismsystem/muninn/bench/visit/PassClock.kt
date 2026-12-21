package io.github.theprismsystem.muninn.bench.visit

private const val NS_PER_SECOND = 1_000_000_000L

enum class PassPhase { WARMING, MEASURING, DONE }

/**
 * Where a pass is at a time from its start: the warm-up, the measured part or done, and how
 * many material pipelines its draws use. Only the base pipelines are used through the warm-up;
 * the rest arrive evenly while the pass is measured, so the first pass meets each one there.
 */
class PassClock(
    private val warmUpNs: Long,
    private val measuredNs: Long,
    private val basePipelines: Int,
    private val pipelines: Int,
) {
    fun phase(elapsedNs: Long): PassPhase =
        when {
            elapsedNs < warmUpNs -> PassPhase.WARMING
            elapsedNs < warmUpNs + measuredNs -> PassPhase.MEASURING
            else -> PassPhase.DONE
        }

    fun pipelinesInUse(elapsedNs: Long): Int {
        val measured = (elapsedNs - warmUpNs).coerceIn(0, measuredNs)
        val extra = (pipelines - basePipelines).toLong()
        return (basePipelines + (extra * measured + measuredNs - 1) / measuredNs).toInt()
    }
}

/** When each frame may start, so frames come at the target frame rate without bursts. */
class Pacer(
    targetFps: Int,
) {
    private val periodNs = NS_PER_SECOND / targetFps

    /** The next frame's start: a period after the last, or now when there was none or it's a period late. */
    fun next(
        nowNs: Long,
        lastNs: Long?,
    ): Long {
        val due = (lastNs ?: return nowNs) + periodNs
        return if (nowNs > due + periodNs) nowNs else due
    }
}
