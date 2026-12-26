package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.fixture
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceSettingsTest {
    private val tuning = fixture("clustertune/tuning-get.json")
    private val device = fixture("clustertune/device-get.json")

    private fun clusterTune(
        firstCore: Int,
        maxKhz: Long?,
        stockMaxKhz: Long,
    ) = ClockCaps(Tuner("clustertune", "Stock"), listOf(CpuCap(firstCore, maxKhz, stockMaxKhz)), null)

    @Test
    fun readsAynsValues() {
        assertEquals(DeviceSettings("High performance", "Custom", 55), thorSettings("2", "6", "55"))
        assertEquals(DeviceSettings("Standard", "Smart"), thorSettings("0", "4", "100"))
        assertEquals(DeviceSettings("Performance", "Quiet"), thorSettings("1\n", "1\n", null))
        assertEquals("Sport", thorSettings(null, "5", null).fanSetting)
    }

    @Test
    fun leavesUnknownValuesUnread() {
        assertEquals(DeviceSettings(), thorSettings("7", "2", "x"))
        assertEquals(DeviceSettings(), thorSettings("null", null, ""))
        // Custom with no readable speed is still Custom.
        assertEquals(DeviceSettings(fanSetting = "Custom"), thorSettings(null, "6", "fast"))
    }

    @Test
    fun readsClusterTunesCaps() {
        val caps = assertNotNull(clusterTuneCaps(tuning, device))
        assertEquals(Tuner("clustertune", "Stock"), caps.tuner)
        assertEquals(
            listOf(CpuCap(0, 2_016_000, 2_016_000), CpuCap(3, 2_803_200, 2_803_200), CpuCap(7, 3_187_200, 3_187_200)),
            caps.cpu,
        )
        assertEquals(GpuCap(680_000_000, 680_000_000), caps.gpu)
        assertEquals(false, caps.underclocked())
    }

    private fun profile(
        id: String,
        name: String,
    ) = tuning.replace(Regex("\"profile\":\\s*\\{[^}]*\\}"), "\"profile\": {\"id\": \"$id\", \"name\": \"$name\"}")

    @Test
    fun marksAClusterBelowStockUnderclocked() {
        val capped =
            profile("bundled_qcs8550_moderate", "Medium Underclock")
                .replace(Regex("\"max_khz\":\\s*3187200"), "\"max_khz\": 2592000")
        assertTrue("2592000" in capped && "bundled_qcs8550_moderate" in capped)
        val caps = assertNotNull(clusterTuneCaps(capped, device))
        assertEquals(Tuner("clustertune", "Medium Underclock"), caps.tuner)
        assertEquals(true, caps.underclocked())
    }

    @Test
    fun keepsTheFirstOfAClusterClusterTuneRepeats() {
        val repeated = tuning.replaceFirst(Regex("\"id\":\\s*3,"), "\"id\": 0,")
        assertTrue(repeated != tuning)
        val caps = assertNotNull(clusterTuneCaps(repeated, device))
        assertEquals(listOf(0, 7), caps.cpu.map { it.firstCore })
    }

    @Test
    fun readsTheStockProfileAsStockCaps() {
        // ClusterTune's Stock profile caps nothing, whatever the clocks read at the moment.
        val warm = tuning.replace(Regex("\"max_khz\":\\s*3187200"), "\"max_khz\": 2592000")
        val caps = assertNotNull(clusterTuneCaps(warm, device))
        assertEquals(CpuCap(7, 3_187_200, 3_187_200), caps.cpu.last())
        assertEquals(false, caps.underclocked())
    }

    @Test
    fun keepsOwnersProfileNamesPrivate() {
        assertEquals("Custom", clusterTuneCaps(profile("user_7f3a", "Callie's gaming"), device)?.tuner?.profile)
        assertEquals(
            "Small Underclock",
            clusterTuneCaps(profile("bundled_qcs8550_small", "Small Underclock"), device)?.tuner?.profile,
        )
    }

    @Test
    fun readsTheFilesWhenClusterTuneCantApplyItsProfile() {
        val unavailable = device.replace(Regex("\"available\":\\s*true"), "\"available\": false")
        assertTrue(unavailable != device)
        assertNull(clusterTuneCaps(tuning, unavailable))
    }

    @Test
    fun dropsValuesTheContractRefuses() {
        val odd =
            device
                .replaceFirst(Regex("\"stock_max_khz\":\\s*2016000"), "\"stock_max_khz\": 0")
                .replace(Regex("\"stock_max_hz\":\\s*680000000"), "\"stock_max_hz\": 0")
        val caps = assertNotNull(clusterTuneCaps(tuning, odd))
        assertEquals(listOf(3, 7), caps.cpu.map { it.firstCore })
        assertNull(caps.gpu)
        val zero =
            profile(
                "bundled_qcs8550_small",
                "Small Underclock",
            ).replaceFirst(Regex("\"max_khz\":\\s*2016000"), "\"max_khz\": 0")
        assertTrue("\"max_khz\": 0" in zero)
        assertEquals(CpuCap(0, null, 2_016_000), clusterTuneCaps(zero, device)?.cpu?.first())
        assertNull(clusterTuneCaps(tuning, "{\"available\": true, \"cpu\": []}"))
        val negative = tuning.replaceFirst(Regex("\"id\":\\s*0"), "\"id\": -1")
        assertEquals(listOf(3, 7), clusterTuneCaps(negative, device)?.cpu?.map { it.firstCore })
        val farCore = tuning.replace(Regex("\"id\":\\s*7"), "\"id\": 31")
        val farDevice = device.replace(Regex("\"id\":\\s*7"), "\"id\": 31")
        assertEquals(listOf(0, 3), clusterTuneCaps(farCore, farDevice)?.cpu?.map { it.firstCore })
    }

    @Test
    fun fallsBackWhenClusterTuneRepliesBadly() {
        assertNull(clusterTuneCaps("{", device))
        assertNull(clusterTuneCaps(tuning, "{}"))
        assertNull(clusterTuneCaps("""{"profile":{"id":"x","name":"X"},"cpu":[],"gpu":null}""", device))
    }

    @Test
    fun readsTheFilesTheShellCanRead() {
        val caps =
            assertNotNull(
                sysfsCaps(
                    listOf(
                        "cat: /sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq: Permission denied" to "2016000",
                        "2803200\n" to "2803200\n",
                        "2592000" to "3187200",
                    ),
                    listOf(0, 3, 7),
                    "680000000\n",
                    "680000000 615000000 124800000 \n",
                ),
            )
        assertNull(caps.tuner)
        assertEquals(
            listOf(CpuCap(0, null, 2_016_000), CpuCap(3, 2_803_200, 2_803_200), CpuCap(7, 2_592_000, 3_187_200)),
            caps.cpu,
        )
        assertEquals(GpuCap(680_000_000, 680_000_000), caps.gpu)
        // Files move with heat, so they never count as an underclock.
        assertNull(caps.underclocked())
    }

    @Test
    fun leavesOutZerosAndAnUnreadableGpu() {
        val caps = assertNotNull(sysfsCaps(listOf("0" to "2016000", "x" to "0"), listOf(0, 3), "680000000", null))
        assertEquals(listOf(CpuCap(0, null, 2_016_000)), caps.cpu)
        assertNull(caps.gpu)
        val denied = "cat: /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies: Permission denied"
        assertNull(sysfsCaps(listOf("0" to "2016000"), listOf(0), "680000000", denied)?.gpu)
    }

    @Test
    fun leavesOutClustersWithNoStockMaximum() {
        val caps = sysfsCaps(listOf("2803200" to "Permission denied"), listOf(3), null, null)
        assertNull(caps)
        val gpuless = assertNotNull(sysfsCaps(listOf("1" to "2"), listOf(0), "680000000", "Permission denied"))
        assertNull(gpuless.gpu)
        val unknownMax = assertNotNull(sysfsCaps(listOf("1" to "2"), listOf(0), "nope", "680000000"))
        assertEquals(GpuCap(null, 680_000_000), unknownMax.gpu)
    }

    @Test
    fun keepsTheContractsCoresAndClusterCountFromTheFiles() {
        val caps = assertNotNull(sysfsCaps(listOf("1" to "2", "1" to "2"), listOf(0, 16), null, null))
        assertEquals(listOf(0), caps.cpu.map { it.firstCore })
        val nine = assertNotNull(sysfsCaps(List(9) { "1" to "2" }, (0..8).toList(), null, null))
        assertEquals((0..7).toList(), nine.cpu.map { it.firstCore })
        assertNull(sysfsCaps(listOf("1" to "2"), listOf(16), null, null))
    }

    @Test
    fun treatsACapAboveStockAsUnread() {
        val caps = assertNotNull(sysfsCaps(listOf("3000000" to "2016000"), listOf(0), null, null))
        assertEquals(CpuCap(0, null, 2_016_000), caps.cpu.single())
    }

    @Test
    fun readsThePolicyList() {
        assertEquals(listOf(0, 3, 7), policyCores("boost\npolicy7\npolicy0\npolicy3\n"))
        assertEquals(emptyList(), policyCores("ls: /sys/devices/system/cpu/cpufreq: Permission denied"))
    }

    @Test
    fun namesWhatChanged() {
        val was = DeviceSettings("High performance", "Custom", 55, clusterTune(7, 2_592_000, 3_187_200))
        val now = DeviceSettings("Standard", "Custom", 70, clusterTune(7, 3_187_200, 3_187_200))
        assertEquals(
            listOf(
                SettingChange(Setting.PERFORMANCE, "High performance", "Standard"),
                SettingChange(Setting.FAN_SPEED, "55", "70"),
                SettingChange(Setting.CPU, "2592000", "3187200"),
            ),
            settingChanges(was, now),
        )
        assertEquals(emptyList(), settingChanges(DeviceSettings(), now))
    }

    @Test
    fun namesASettingReadAtStartThatCantBeReadNow() {
        val was = DeviceSettings("High performance", "Custom", 55, clusterTune(7, 2_592_000, 3_187_200))
        assertEquals(
            listOf(
                SettingChange(Setting.PERFORMANCE, "High performance", null),
                SettingChange(Setting.FAN, "Custom", null),
                SettingChange(Setting.CPU, "Stock", null),
            ),
            settingChanges(was, DeviceSettings()),
        )
        // A fan moved off Custom has no speed to read, and the fan change says so already.
        assertEquals(
            listOf(SettingChange(Setting.FAN, "Custom", "Smart")),
            settingChanges(
                DeviceSettings(fanSetting = "Custom", fanSpeedPercent = 55),
                DeviceSettings(fanSetting = "Smart"),
            ),
        )
        assertEquals(
            listOf(SettingChange(Setting.FAN_SPEED, "55", null)),
            settingChanges(
                DeviceSettings(fanSetting = "Custom", fanSpeedPercent = 55),
                DeviceSettings(fanSetting = "Custom"),
            ),
        )
    }

    @Test
    fun namesAChangedTunerProfileAndGpu() {
        val was = clusterTune(0, 2_016_000, 2_016_000).copy(gpu = GpuCap(680_000_000, 680_000_000))
        val now = was.copy(tuner = Tuner("clustertune", "Small Underclock"), gpu = GpuCap(615_000_000, 680_000_000))
        assertEquals(
            listOf(
                SettingChange(Setting.CPU, "Stock", "Small Underclock"),
                SettingChange(Setting.GPU, "680000000", "615000000"),
            ),
            settingChanges(DeviceSettings(clocks = was), DeviceSettings(clocks = now)),
        )
        val fan = settingChanges(DeviceSettings(fanSetting = "Smart"), DeviceSettings(fanSetting = "Sport"))
        assertEquals(listOf(SettingChange(Setting.FAN, "Smart", "Sport")), fan)
    }

    @Test
    fun comparesCapsOnlyWhenClusterTuneGaveThemAtStart() {
        val tuned = clusterTune(7, 2_592_000, 3_187_200)
        val files = tuned.copy(tuner = null, cpu = listOf(CpuCap(7, 3_187_200, 3_187_200)))
        // Started with ClusterTune's caps, the session can't tell from Android's files whether they moved.
        assertEquals(
            listOf(SettingChange(Setting.CPU, "Stock", null)),
            settingChanges(DeviceSettings(clocks = tuned), DeviceSettings(clocks = files)),
        )
        assertEquals(emptyList(), settingChanges(DeviceSettings(clocks = files), DeviceSettings(clocks = tuned)))
    }

    @Test
    fun readsTheFanSpeedOnlyForACustomFan() {
        assertEquals(55, thorSettings("2", "6", " 55 ").fanSpeedPercent)
        assertNull(thorSettings("2", "6", "fast").fanSpeedPercent)
        assertNull(thorSettings("2", "6", "101").fanSpeedPercent)
        assertNull(thorSettings("2", "6", "-1").fanSpeedPercent)
        assertNull(thorSettings("2", "4", "55").fanSpeedPercent)
        assertNull(thorSettings(null, null, "55").fanSpeedPercent)
    }

    @Test
    fun saysWhetherATunerCappedAnything() {
        val tuner = Tuner("clustertune", "Medium Underclock")
        val stockCpu = listOf(CpuCap(0, 2_016_000, 2_016_000))
        assertNull(ClockCaps(null, stockCpu, null).underclocked())
        assertNull(ClockCaps(tuner, listOf(CpuCap(0, null, 2_016_000)), GpuCap(null, 680_000_000)).underclocked())
        assertEquals(false, ClockCaps(tuner, stockCpu, null).underclocked())
        assertEquals(false, ClockCaps(tuner, stockCpu, GpuCap(null, 680_000_000)).underclocked())
        assertEquals(true, ClockCaps(tuner, stockCpu, GpuCap(550_000_000, 680_000_000)).underclocked())
    }

    @Test
    fun namesTheFirstClusterThatMovedUnderOneProfile() {
        val tuner = Tuner("clustertune", "Custom")
        val was = ClockCaps(tuner, listOf(CpuCap(0, 2_016_000, 2_016_000), CpuCap(7, 3_187_200, 3_187_200)), null)
        val moved = was.copy(cpu = listOf(CpuCap(0, 2_016_000, 2_016_000), CpuCap(7, 2_592_000, 3_187_200)))
        assertEquals(
            listOf(SettingChange(Setting.CPU, "3187200", "2592000")),
            settingChanges(DeviceSettings(clocks = was), DeviceSettings(clocks = moved)),
        )
        val gone = was.copy(cpu = was.cpu.take(1))
        assertEquals(
            listOf(SettingChange(Setting.CPU, "3187200", null)),
            settingChanges(DeviceSettings(clocks = was), DeviceSettings(clocks = gone)),
        )
    }

    @Test
    fun offersQuietAmongTheFanSettings() {
        assertEquals(listOf("Quiet", "Smart", "Sport", "Custom"), FAN_SETTINGS)
        assertFalse(ClockCaps(null, listOf(CpuCap(0, 1, 2)), null).underclocked() == true)
    }
}
