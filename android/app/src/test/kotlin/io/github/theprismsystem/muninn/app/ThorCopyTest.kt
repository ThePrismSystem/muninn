package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.ClusterTuneAccess
import io.github.theprismsystem.muninn.device.RawValue
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.Source
import io.github.theprismsystem.muninn.session.ClockCaps
import io.github.theprismsystem.muninn.session.CpuCap
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.GpuCap
import io.github.theprismsystem.muninn.session.Setting
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.Tuner
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThorCopyTest {
    private val cpu =
        listOf(CpuCap(0, 2_016_000, 2_016_000), CpuCap(3, 2_803_200, 2_803_200), CpuCap(7, 2_592_000, 3_187_200))
    private val tuned = ClockCaps(Tuner("clustertune", "Medium Underclock"), cpu, GpuCap(550_000_000, 680_000_000))
    private val files = ClockCaps(null, cpu.mapIndexed { i, cap -> if (i == 0) cap.copy(maxKhz = null) else cap }, null)

    private fun reading(
        caps: ClockCaps?,
        access: ClusterTuneAccess = ClusterTuneAccess.NOT_INSTALLED,
    ) = Reading(DeviceSettings(clocks = caps), access)

    @Test
    fun namesTheFanWithItsSpeed() {
        assertEquals("Custom · 55%", fanText(DeviceSettings(fanSetting = "Custom", fanSpeedPercent = 55)))
        assertEquals("Custom", fanText(DeviceSettings(fanSetting = "Custom")))
        assertEquals("Smart", fanText(DeviceSettings(fanSetting = "Smart")))
        assertNull(fanText(DeviceSettings()))
    }

    @Test
    fun writesEachCapInGigahertzAndTheGpuInMegahertz() {
        assertEquals("CPU 2.02, 2.80, 2.59\u00A0GHz · GPU 550\u00A0MHz", capsLine(tuned))
        assertEquals("CPU unread, 2.80, 2.59\u00A0GHz", capsLine(files))
    }

    @Test
    fun showsATuningProfileWithItsCaps() {
        val copy = capsCopy(reading(tuned, ClusterTuneAccess.ALLOWED))
        assertEquals("Medium Underclock", copy.value)
        assertEquals(listOf("CPU 2.02, 2.80, 2.59\u00A0GHz · GPU 550\u00A0MHz"), copy.notes)
        assertFalse(copy.askClusterTune)
    }

    @Test
    fun saysCapsFromAndroidMoveWithHeat() {
        val copy = capsCopy(reading(files))
        assertEquals("CPU unread, 2.80, 2.59\u00A0GHz", copy.value)
        assertEquals(1, copy.notes.size)
        assertTrue("heat" in copy.notes.single())
    }

    @Test
    fun offersClusterTuneUntilItAnswers() {
        for (access in listOf(ClusterTuneAccess.NOT_ASKED, ClusterTuneAccess.PENDING, ClusterTuneAccess.DENIED)) {
            val copy = capsCopy(reading(files, access))
            assertTrue(copy.askClusterTune, "$access")
            assertEquals(2, copy.notes.size, "$access")
        }
        assertTrue("again" in capsCopy(reading(files, ClusterTuneAccess.PENDING)).notes.last())
        assertFalse(capsCopy(reading(files, ClusterTuneAccess.NOT_INSTALLED)).askClusterTune)
    }

    @Test
    fun saysWhenClusterTuneDidntAnswer() {
        val copy = capsCopy(reading(files, ClusterTuneAccess.ALLOWED))
        assertEquals("CPU unread, 2.80, 2.59\u00A0GHz", copy.value)
        assertEquals(listOf("ClusterTune didn't answer this time, so these come from Android."), copy.notes)
        assertFalse(copy.askClusterTune)
    }

    @Test
    fun saysAnUnreadGpuCapIsUnread() {
        assertEquals(
            "CPU 2.02\u00A0GHz · GPU unread",
            capsLine(ClockCaps(null, cpu.take(1), GpuCap(null, 680_000_000))),
        )
    }

    @Test
    fun namesEveryStateInDebugInfo() {
        val names =
            ClusterTuneAccess.entries.associateWith { access ->
                thorLines(Reading(DeviceSettings(), access)).first { it.label == "ClusterTune" }.value
            }
        assertEquals(
            mapOf(
                ClusterTuneAccess.NOT_INSTALLED to "Not installed",
                ClusterTuneAccess.NOT_ASKED to "Not asked",
                ClusterTuneAccess.PENDING to "Waiting for an answer",
                ClusterTuneAccess.DENIED to "Refused",
                ClusterTuneAccess.ALLOWED to "Allowed",
            ),
            names,
        )
        val unread = thorLines(Reading(DeviceSettings(), ClusterTuneAccess.NOT_INSTALLED))
        assertEquals(listOf("Unread", "Unread", "Couldn't read"), unread.takeLast(3).map { it.value })
        val fromFiles =
            thorLines(
                Reading(
                    DeviceSettings(clocks = files),
                    ClusterTuneAccess.ALLOWED,
                    listOf(RawValue("tuning.get", "Medium Underclock", Source.CLUSTERTUNE)),
                ),
            )
        assertEquals("Medium Underclock (ClusterTune)", fromFiles.first().value)
        assertEquals("From Android: CPU unread, 2.80, 2.59\u00A0GHz", fromFiles.last().value)
        val fan =
            thorLines(
                Reading(DeviceSettings(fanSetting = "Custom", fanSpeedPercent = 55), ClusterTuneAccess.NOT_INSTALLED),
            )
        assertEquals("Custom · 55%", fan.first { it.label == "Fan" }.value)
    }

    @Test
    fun saysWhenNothingCouldBeRead() {
        assertEquals("Couldn't read", capsCopy(reading(null)).value)
        assertEquals("Couldn't read", capsCopy(null).value)
        assertTrue(capsCopy(reading(null, ClusterTuneAccess.ALLOWED)).notes.isNotEmpty())
        assertTrue(capsCopy(reading(null)).unread)
        assertFalse(capsCopy(reading(files)).unread)
        assertEquals(listOf("Muninn needs Shizuku or ClusterTune to read these."), capsCopy(reading(null)).notes)
    }

    @Test
    fun namesEachChange() {
        assertEquals(
            "Performance mode is Standard now. This session runs in High performance.",
            changeText(SettingChange(Setting.PERFORMANCE, "High performance", "Standard")),
        )
        assertEquals(
            "The fan is on Sport now. This session runs with Smart.",
            changeText(SettingChange(Setting.FAN, "Smart", "Sport")),
        )
        assertEquals(
            "The fan is at\u00A070% now. This session runs at\u00A055%.",
            changeText(SettingChange(Setting.FAN_SPEED, "55", "70")),
        )
        assertEquals(
            "ClusterTune's profile is Stock now. This session runs with Medium Underclock.",
            changeText(SettingChange(Setting.CPU, "Medium Underclock", "Stock")),
        )
        assertEquals(
            "ClusterTune's CPU caps have changed since the session started.",
            changeText(SettingChange(Setting.CPU, "2592000", "3187200")),
        )
        assertEquals(
            "ClusterTune's GPU cap is 615\u00A0MHz now. This session runs at\u00A0680\u00A0MHz.",
            changeText(SettingChange(Setting.GPU, "680000000", "615000000")),
        )
    }

    @Test
    fun saysWhichSettingItCantReadNow() {
        assertEquals(
            "Muninn can't read the performance mode now. This session runs in High performance.",
            changeText(SettingChange(Setting.PERFORMANCE, "High performance", null)),
        )
        assertEquals(
            "Muninn can't read the fan setting now. This session runs with Smart.",
            changeText(SettingChange(Setting.FAN, "Smart", null)),
        )
        assertEquals(
            "Muninn can't read the fan speed now. This session runs at\u00A055%.",
            changeText(SettingChange(Setting.FAN_SPEED, "55", null)),
        )
        assertEquals(
            "Muninn can't read ClusterTune's caps now. This session runs with Medium Underclock.",
            changeText(SettingChange(Setting.CPU, "Medium Underclock", null)),
        )
        assertEquals(
            "Muninn can't read ClusterTune's caps now.",
            changeText(SettingChange(Setting.CPU, "2592000", null)),
        )
        assertEquals(
            "Muninn can't read ClusterTune's GPU cap now. This session runs at\u00A0680\u00A0MHz.",
            changeText(SettingChange(Setting.GPU, "680000000", null)),
        )
    }

    @Test
    fun listsWhatWasReadForDebugInfo() {
        val raw =
            listOf(
                RawValue("performance_mode", "2", Source.ANDROID),
                RawValue("fan_speed", "55", Source.SHELL),
                RawValue("fan_mode", null, null),
            )
        val lines =
            thorLines(Reading(DeviceSettings("High performance", null, null, tuned), ClusterTuneAccess.ALLOWED, raw))
        assertEquals(DebugLine("performance_mode", "2 (Android)"), lines.first { it.label == "performance_mode" })
        assertEquals(DebugLine("fan_speed", "55 (shell)"), lines.first { it.label == "fan_speed" })
        assertEquals("Unread", lines.first { it.label == "fan_mode" }.value)
        assertEquals("Allowed", lines.first { it.label == "ClusterTune" }.value)
        assertEquals(
            "Medium Underclock: CPU 2.02, 2.80, 2.59\u00A0GHz · GPU 550\u00A0MHz",
            lines.first { it.label == "Clock caps" }.value,
        )
        assertEquals(listOf(DebugLine("Thor settings", "Not read yet", mono = false)), thorLines(null))
    }
}
