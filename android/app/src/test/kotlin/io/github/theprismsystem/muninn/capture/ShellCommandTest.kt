package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShellCommandTest {
    @Test
    fun allowsListingLayers() {
        assertTrue(allowedCommand(listOf("dumpsys", "SurfaceFlinger", "--list")))
    }

    @Test
    fun allowsOneLayersLatency() {
        val layer = "d7d6818 com.example/com.example.Main#113"
        assertTrue(allowedCommand(listOf("dumpsys", "SurfaceFlinger", "--latency", layer)))
    }

    @Test
    fun allowsReadingTheThorsSettings() {
        for (name in THOR_SETTING_NAMES) {
            assertTrue(allowedCommand(systemSettingCommand(name)), name)
            assertTrue(allowedCommand(listOf("settings", "get", "system", name)), name)
        }
    }

    @Test
    fun allowsReadingClockCaps() {
        val allowed =
            listOf(
                LIST_CPU_POLICIES,
                listOf("ls", "/sys/devices/system/cpu/cpufreq"),
                readFileCommand(policyFile(0, "scaling_max_freq")),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy7/cpuinfo_max_freq"),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy10/scaling_max_freq"),
                readFileCommand(GPU_MAX_FILE),
                readFileCommand(GPU_FREQUENCIES_FILE),
            )
        for (args in allowed) assertTrue(allowedCommand(args), "refused $args")
    }

    @Test
    fun refusesOtherSettingsAndFiles() {
        val refused =
            listOf(
                listOf("settings", "put", "system", "performance_mode", "0"),
                listOf("settings", "get", "secure", "android_id"),
                listOf("settings", "get", "system", "screen_brightness"),
                listOf("settings", "get", "system"),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy0/../../../../../data/x"),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy0/scaling_setspeed"),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy100/scaling_max_freq"),
                listOf("cat", "/sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq", "/data/x"),
                listOf("cat", "/sys/class/kgsl/kgsl-3d0/max_gpuclk\n"),
                listOf("ls", "/sys"),
                listOf("ls", "/sys/devices/system/cpu/cpufreq", "-R"),
            )
        for (args in refused) assertFalse(allowedCommand(args), "allowed $args")
    }

    @Test
    fun refusesEverythingElse() {
        val refused =
            listOf(
                emptyList(),
                listOf("sh", "-c", "id"),
                listOf("dumpsys", "SurfaceFlinger"),
                listOf("dumpsys", "SurfaceFlinger", "--latency"),
                listOf("dumpsys", "SurfaceFlinger", "--latency", ""),
                listOf("dumpsys", "SurfaceFlinger", "--latency", "a\nb"),
                listOf("dumpsys", "SurfaceFlinger", "--latency", "a", "b"),
                listOf("dumpsys", "SurfaceFlinger", "--list", "--latency"),
                listOf("dumpsys", "activity"),
            )
        for (args in refused) assertFalse(allowedCommand(args), "allowed $args")
    }
}
