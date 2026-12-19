package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.capture.GPU_CLOCK_FILE
import io.github.theprismsystem.muninn.capture.GPU_TEMP_FILE
import io.github.theprismsystem.muninn.capture.GPU_THERMAL_FILE
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellSession
import io.github.theprismsystem.muninn.capture.readFileCommand

private const val MILLIDEGREES = 1_000.0

/** What the GPU's kgsl files said at one moment; null for a file the shell couldn't read. */
data class GpuSample(
    val clockHz: Long?,
    val tempC: Double?,
    val thermalLevel: Int?,
)

/** Reads the three kgsl files' text; [temp] is in millidegrees. Anything else is null. */
fun parseGpuSample(
    clock: String?,
    temp: String?,
    thermal: String?,
): GpuSample =
    GpuSample(
        clock?.trim()?.toLongOrNull(),
        temp?.trim()?.toLongOrNull()?.let { it / MILLIDEGREES },
        thermal?.trim()?.toIntOrNull(),
    )

/** Samples the GPU through the shell. Once Shizuku stops answering, samples are empty. */
class GpuSampler(
    shell: Shell,
) {
    private val session = ShellSession(shell)

    suspend fun sample(): GpuSample = parseGpuSample(read(GPU_CLOCK_FILE), read(GPU_TEMP_FILE), read(GPU_THERMAL_FILE))

    private suspend fun read(path: String): String? = session.run(readFileCommand(path))
}

/** The range a pass's samples covered. Each value is null when no sample read it. */
data class GpuWatch(
    val clockMinHz: Long?,
    val clockMaxHz: Long?,
    val thermalLevelMax: Int?,
    val tempMaxC: Double?,
) {
    /** Heat took the GPU's clock down during the pass; null when the thermal level couldn't be read. */
    val throttled: Boolean?
        get() = thermalLevelMax?.let { it > 0 }
}

fun watch(samples: List<GpuSample>): GpuWatch {
    val clocks = samples.mapNotNull { it.clockHz }
    return GpuWatch(
        clocks.minOrNull(),
        clocks.maxOrNull(),
        samples.mapNotNull { it.thermalLevel }.maxOrNull(),
        samples.mapNotNull { it.tempC }.maxOrNull(),
    )
}
