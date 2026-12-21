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

/** The GPU's clock now, in Hz. */
internal const val GPU_CLOCK_FILE = "/sys/class/kgsl/kgsl-3d0/gpuclk"

/** The GPU's temperature, in millidegrees Celsius. */
internal const val GPU_TEMP_FILE = "/sys/class/kgsl/kgsl-3d0/temp"

/** How many clock levels heat has taken off the GPU's top; 0 when none. */
internal const val GPU_THERMAL_FILE = "/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel"

internal fun readFileCommand(path: String): List<String> = listOf("cat", path)

/** What a player leaves in its shared files folder that names the games the owner has run in it. */
enum class GameFiles { READINESS, CEMU }

/** The players whose game lists Muninn reads, by package. */
internal val GAME_LIST_PACKAGES =
    mapOf(
        "dev.nxnative.android.peanuts" to GameFiles.READINESS,
        "dev.asterwake.android" to GameFiles.READINESS,
        "dev.bananative.android" to GameFiles.READINESS,
        "info.cemu.cemu" to GameFiles.CEMU,
    )

internal const val CEMU_TITLES = "title_list_cache.xml"
internal val READINESS_FILE = Regex("readiness-[0-9A-Fa-f]{16}\\.txt")

/** The shell user's path to a package's shared files folder on the primary storage. */
internal fun playerFilesFolder(pkg: String): String = "/storage/self/primary/Android/data/$pkg/files"

/** Newest first, so the games run last come first. */
internal fun listFolderCommand(path: String): List<String> = listOf("ls", "-t", path)

/** Listing a game-list player's files folder, or reading one of its game files there; folders compare exactly. */
private fun allowedGameFile(args: List<String>): Boolean {
    val path = args.lastOrNull().orEmpty()
    val folders = GAME_LIST_PACKAGES.mapKeys { playerFilesFolder(it.key) }
    if (args == listFolderCommand(path)) return path in folders
    val name = path.substringAfterLast('/')
    return args == readFileCommand(path) &&
        when (folders[path.substringBeforeLast('/')]) {
            GameFiles.READINESS -> READINESS_FILE.matches(name)
            GameFiles.CEMU -> name == CEMU_TITLES
            null -> false
        }
}

private val GPU_FILES = listOf(GPU_MAX_FILE, GPU_FREQUENCIES_FILE, GPU_CLOCK_FILE, GPU_TEMP_FILE, GPU_THERMAL_FILE)

private val READABLE_FILE =
    Regex(
        "^$CPUFREQ/policy[0-9]{1,2}/(scaling_max_freq|cpuinfo_max_freq)$|" +
            GPU_FILES.joinToString("|") { "^${Regex.escape(it)}$" },
    )

/**
 * Whether the shell service may run [args]: listing SurfaceFlinger's layers or one layer's
 * frame latency, reading the Thor's performance and fan settings, reading the CPU and GPU
 * clock caps, reading the GPU's clock, temperature and thermal level, or reading the game
 * lists Peanuts Native, Asterwake, Banana Native and Cemu keep. A layer name is one line of
 * `--list` output, so it is never empty and never holds a control character.
 */
fun allowedCommand(args: List<String>): Boolean {
    val last = args.lastOrNull().orEmpty()
    return args == LIST_LAYERS ||
        (args == latencyCommand(last) && last.isNotEmpty() && last.none(Char::isISOControl)) ||
        (args == systemSettingCommand(last) && last in THOR_SETTING_NAMES) ||
        args == LIST_CPU_POLICIES ||
        (args == readFileCommand(last) && READABLE_FILE.matches(last)) ||
        allowedGameFile(args)
}
