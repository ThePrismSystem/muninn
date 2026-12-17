package io.github.theprismsystem.muninn.capture

/** The AYN settings Muninn reads: the performance mode, the fan mode and the custom fan speed. */
internal val THOR_SETTING_NAMES = listOf("performance_mode", "fan_mode", "fan_speed")

internal fun systemSettingCommand(name: String): List<String> = listOf("settings", "get", "system", name)

private const val CPUFREQ = "/sys/devices/system/cpu/cpufreq"
internal val LIST_CPU_POLICIES = listOf("ls", CPUFREQ)

internal fun policyFile(
    firstCore: Int,
    name: String,
): String = "$CPUFREQ/policy$firstCore/$name"

internal const val GPU_MAX_FILE = "/sys/class/kgsl/kgsl-3d0/max_gpuclk"
internal const val GPU_FREQUENCIES_FILE = "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies"

internal fun readFileCommand(path: String): List<String> = listOf("cat", path)

private val READABLE_FILE =
    Regex("^$CPUFREQ/policy[0-9]{1,2}/(scaling_max_freq|cpuinfo_max_freq)$|^$GPU_MAX_FILE$|^$GPU_FREQUENCIES_FILE$")

/**
 * Whether the shell service may run [args]: listing SurfaceFlinger's layers or one layer's
 * frame latency, reading the Thor's performance and fan settings, or reading the CPU and GPU
 * clock caps. A layer name is one line of `--list` output, so it is never empty and never
 * holds a control character.
 */
fun allowedCommand(args: List<String>): Boolean {
    val last = args.lastOrNull().orEmpty()
    return args == LIST_LAYERS ||
        (args == latencyCommand(last) && last.isNotEmpty() && last.none(Char::isISOControl)) ||
        (args == systemSettingCommand(last) && last in THOR_SETTING_NAMES) ||
        args == LIST_CPU_POLICIES ||
        (args == readFileCommand(last) && READABLE_FILE.matches(last))
}
