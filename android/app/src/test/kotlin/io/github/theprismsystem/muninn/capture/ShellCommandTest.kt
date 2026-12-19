package io.github.theprismsystem.muninn.capture

import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun allowsThePlayersGameFiles() {
        for (pkg in GAME_LIST_PACKAGES.keys) {
            assertTrue(allowedCommand(listFolderCommand(playerFilesFolder(pkg))), pkg)
        }
        val peanuts = playerFilesFolder("dev.nxnative.android.peanuts")
        assertTrue(allowedCommand(readFileCommand("$peanuts/readiness-0100152000022000.txt")))
        assertTrue(
            allowedCommand(
                readFileCommand("${playerFilesFolder("dev.bananative.android")}/readiness-0400a3a01ee4c000.txt"),
            ),
        )
        assertTrue(allowedCommand(readFileCommand("${playerFilesFolder("info.cemu.cemu")}/$CEMU_TITLES")))
    }

    @Test
    fun refusesOtherGameFiles() {
        val peanuts = playerFilesFolder("dev.nxnative.android.peanuts")
        val cemu = playerFilesFolder("info.cemu.cemu")
        val refused =
            listOf(
                listFolderCommand(playerFilesFolder("dev.igawa6.edenduo")),
                listFolderCommand("/storage/self/primary/Android/data"),
                listFolderCommand("$peanuts/saves"),
                listOf("ls", peanuts),
                listOf("ls", "-t", peanuts, "/storage"),
                readFileCommand("$peanuts/readiness-../x.txt"),
                readFileCommand("$peanuts/readiness-010015200002200.txt"),
                readFileCommand("$peanuts/readiness-0100152000022000.txt.bak"),
                readFileCommand("$peanuts/saves/readiness-0100152000022000.txt"),
                readFileCommand("$cemu/readiness-0100152000022000.txt"),
                readFileCommand("$peanuts/$CEMU_TITLES"),
                readFileCommand("${playerFilesFolder("dev.nxnative.android.peanutsX")}/readiness-0100152000022000.txt"),
                readFileCommand("${playerFilesFolder("devXnxnative.android.peanuts")}/readiness-0100152000022000.txt"),
            )
        for (args in refused) assertFalse(allowedCommand(args), "$args")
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

    @Test
    fun allowsTheGpuClockTemperatureAndThermalLevel() {
        assertEquals("/sys/class/kgsl/kgsl-3d0/gpuclk", GPU_CLOCK_FILE)
        assertEquals("/sys/class/kgsl/kgsl-3d0/temp", GPU_TEMP_FILE)
        assertEquals("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", GPU_THERMAL_FILE)
        for (file in listOf(GPU_CLOCK_FILE, GPU_TEMP_FILE, GPU_THERMAL_FILE)) {
            assertTrue(allowedCommand(readFileCommand(file)), "refused $file")
        }
    }

    @Test
    fun refusesOtherKgslFiles() {
        assertFalse(allowedCommand(listOf("cat", "/sys/class/kgsl/kgsl-3d0/devfreq/governor")))
        assertFalse(allowedCommand(listOf("cat", "/sys/class/kgsl/kgsl-3d0/temp2")))
        assertFalse(allowedCommand(listOf("ls", GPU_CLOCK_FILE)))
        assertFalse(allowedCommand(listOf("cat", GPU_CLOCK_FILE, GPU_TEMP_FILE)))
    }
}
