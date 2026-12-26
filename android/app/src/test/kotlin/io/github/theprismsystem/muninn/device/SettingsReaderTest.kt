package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.app.FakeDeviceFacts
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.data.fixture
import io.github.theprismsystem.muninn.session.CpuCap
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.Tuner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CPUFREQ = "/sys/devices/system/cpu/cpufreq"

/** A Thor's shell: AYN's settings and the clock files, policy0's cap unreadable as on the real one. */
private val THOR_SHELL =
    mapOf(
        listOf("settings", "get", "system", "performance_mode") to "2\n",
        listOf("settings", "get", "system", "fan_mode") to "6\n",
        listOf("settings", "get", "system", "fan_speed") to "55\n",
        listOf("ls", CPUFREQ) to "boost\npolicy0\npolicy3\npolicy7\n",
        listOf("cat", "$CPUFREQ/policy0/scaling_max_freq") to
            "cat: $CPUFREQ/policy0/scaling_max_freq: Permission denied\n",
        listOf("cat", "$CPUFREQ/policy0/cpuinfo_max_freq") to "2016000\n",
        listOf("cat", "$CPUFREQ/policy3/scaling_max_freq") to "2803200\n",
        listOf("cat", "$CPUFREQ/policy3/cpuinfo_max_freq") to "2803200\n",
        listOf("cat", "$CPUFREQ/policy7/scaling_max_freq") to "2592000\n",
        listOf("cat", "$CPUFREQ/policy7/cpuinfo_max_freq") to "3187200\n",
        listOf("cat", "/sys/class/kgsl/kgsl-3d0/max_gpuclk") to "680000000\n",
        listOf("cat", "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies") to "680000000 124800000 \n",
    )

private class MapShell(
    private val answers: Map<List<String>, String> = THOR_SHELL,
    private val failure: Exception? = null,
) : Shell {
    val calls = mutableListOf<List<String>>()

    override suspend fun run(args: List<String>): String {
        calls += args
        failure?.let { throw it }
        return answers[args] ?: error("unexpected $args")
    }
}

private class ThrowingClusterTune : ClusterTuneApi {
    override fun call(method: String): ClusterTuneReply? = error("provider broke")
}

private class FakeClusterTune(
    var replies: Map<String, ClusterTuneReply?> =
        mapOf(
            "tuning.get" to ClusterTuneReply(true, "ok", fixture("clustertune/tuning-get.json")),
            "device.get" to ClusterTuneReply(true, "ok", fixture("clustertune/device-get.json")),
        ),
) : ClusterTuneApi {
    val calls = mutableListOf<String>()

    override fun call(method: String): ClusterTuneReply? = replies[method].also { calls += method }
}

private class Grant(
    override var clusterTuneInstall: Long? = null,
) : ClusterTuneGrant

/** When the fake facts say ClusterTune was installed. */
private const val INSTALLED_AT = 1_765_000_000_000L

private fun refused(code: String) = mapOf("tuning.get" to ClusterTuneReply(false, code, null))

class SettingsReaderTest {
    private val facts = FakeDeviceFacts()

    /** Android's system settings Muninn may read directly; anything else is refused. */
    private var system = mapOf<String, String>()
    private val shell = MapShell()
    private val clusterTune = FakeClusterTune()
    private val grant = Grant()

    private fun reader(shell: Shell = this.shell) =
        DeviceSettingsReader(facts, { system[it] }, shell, clusterTune, grant, Dispatchers.Unconfined)

    private fun withClusterTune() {
        facts.installed += CLUSTERTUNE_PACKAGE to "1.5.0"
        facts.installTimes[CLUSTERTUNE_PACKAGE] = INSTALLED_AT
    }

    @Test
    fun readsSettingsDirectlyFirst() =
        runTest {
            system = mapOf("performance_mode" to "1", "fan_mode" to "4", "fan_speed" to "55")
            val reading = reader().read(askClusterTune = false)
            assertEquals("Performance", reading.settings.performanceMode)
            assertEquals("Smart", reading.settings.fanSetting)
            assertNull(reading.settings.fanSpeedPercent)
            assertTrue(shell.calls.none { it.first() == "settings" })
        }

    @Test
    fun asksTheShellWhenAndroidRefuses() =
        runTest {
            val reading = reader().read(askClusterTune = false)
            assertEquals(DeviceSettings("High performance", "Custom", 55, reading.settings.clocks), reading.settings)
            assertEquals(ClusterTuneAccess.NOT_INSTALLED, reading.clusterTune)
        }

    @Test
    fun readsCapsFromTheFilesWithoutClusterTune() =
        runTest {
            val caps = assertNotNull(reader().read(askClusterTune = false).settings.clocks)
            assertNull(caps.tuner)
            assertEquals(CpuCap(0, null, 2_016_000), caps.cpu.first())
            assertEquals(CpuCap(7, 2_592_000, 3_187_200), caps.cpu.last())
            assertEquals(680_000_000, caps.gpu?.maxHz)
        }

    @Test
    fun readsCapsFromClusterTuneOnceAllowed() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            val reading = reader().read(askClusterTune = false)
            assertEquals(ClusterTuneAccess.ALLOWED, reading.clusterTune)
            assertEquals(Tuner("clustertune", "Stock"), reading.settings.clocks?.tuner)
            assertTrue(shell.calls.none { it.first() == "cat" || it.first() == "ls" })
        }

    @Test
    fun neverCallsClusterTuneBeforeTheOwnerAsks() =
        runTest {
            withClusterTune()
            val reading = reader().read(askClusterTune = false)
            assertEquals(emptyList(), clusterTune.calls)
            assertEquals(ClusterTuneAccess.NOT_ASKED, reading.clusterTune)
            assertNull(reading.settings.clocks?.tuner)
        }

    @Test
    fun asksClusterTuneWhenTheOwnerDoes() =
        runTest {
            withClusterTune()
            clusterTune.replies = refused("access_pending")
            val reading = reader().read(askClusterTune = true)
            assertEquals(listOf("tuning.get"), clusterTune.calls)
            assertEquals(ClusterTuneAccess.PENDING, reading.clusterTune)
            assertNotNull(reading.settings.clocks)
            assertNull(grant.clusterTuneInstall)
            reader().read(askClusterTune = false)
            assertEquals(listOf("tuning.get"), clusterTune.calls)
        }

    @Test
    fun remembersClusterTuneOnceItAnswers() =
        runTest {
            withClusterTune()
            reader().read(askClusterTune = true)
            assertEquals(INSTALLED_AT, grant.clusterTuneInstall)
            reader().read(askClusterTune = false)
            assertEquals(listOf("tuning.get", "device.get", "tuning.get", "device.get"), clusterTune.calls)
        }

    @Test
    fun stopsCallingWhenClusterTuneRefuses() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            clusterTune.replies = refused("access_denied")
            val reading = reader().read(askClusterTune = false)
            assertEquals(ClusterTuneAccess.DENIED, reading.clusterTune)
            assertNull(grant.clusterTuneInstall)
            assertNull(reading.settings.clocks?.tuner)
        }

    @Test
    fun keepsTheGrantThroughOtherErrors() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            clusterTune.replies = refused("host_unavailable")
            val reading = reader().read(askClusterTune = false)
            assertEquals(ClusterTuneAccess.ALLOWED, reading.clusterTune)
            assertEquals(INSTALLED_AT, grant.clusterTuneInstall)
            assertNull(reading.settings.clocks?.tuner)
        }

    @Test
    fun treatsAClusterTuneWithoutTheApiAsNotInstalled() =
        runTest {
            withClusterTune()
            clusterTune.replies = emptyMap()
            assertEquals(ClusterTuneAccess.NOT_INSTALLED, reader().read(askClusterTune = true).clusterTune)
        }

    @Test
    fun fallsBackWhenClusterTuneThrows() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            val reader =
                DeviceSettingsReader(facts, { system[it] }, shell, ThrowingClusterTune(), grant, Dispatchers.Unconfined)
            val reading = reader.read(askClusterTune = false)
            // A call that fails isn't ClusterTune's answer, so the grant stands.
            assertEquals(ClusterTuneAccess.ALLOWED, reading.clusterTune)
            assertEquals(INSTALLED_AT, grant.clusterTuneInstall)
            assertNull(reading.settings.clocks?.tuner)
            assertNotNull(reading.settings.clocks)
        }

    @Test
    fun asksAgainAfterClusterTuneIsReinstalled() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            facts.installTimes[CLUSTERTUNE_PACKAGE] = INSTALLED_AT + 1
            assertEquals(ClusterTuneAccess.NOT_ASKED, reader().read(askClusterTune = false).clusterTune)
            assertEquals(emptyList(), clusterTune.calls)
            assertEquals(ClusterTuneAccess.ALLOWED, reader().read(askClusterTune = true).clusterTune)
            assertEquals(INSTALLED_AT + 1, grant.clusterTuneInstall)
        }

    @Test
    fun takesBackTheGrantOnlyWhenClusterTuneSaysSo() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            clusterTune.replies = emptyMap()
            assertEquals(ClusterTuneAccess.ALLOWED, reader().read(askClusterTune = false).clusterTune)
            assertEquals(INSTALLED_AT, grant.clusterTuneInstall)
            clusterTune.replies = refused("access_pending")
            assertEquals(ClusterTuneAccess.PENDING, reader().read(askClusterTune = false).clusterTune)
            assertNull(grant.clusterTuneInstall)
        }

    @Test
    fun readsTheFilesWhenClusterTunesSecondAnswerFails() =
        runTest {
            withClusterTune()
            grant.clusterTuneInstall = INSTALLED_AT
            val tuningOk = ClusterTuneReply(true, "ok", fixture("clustertune/tuning-get.json"))
            for (device in listOf(
                ClusterTuneReply(false, "gpu_busy", null),
                ClusterTuneReply(true, "ok", null),
                null,
            )) {
                clusterTune.replies = mapOf("tuning.get" to tuningOk, "device.get" to device)
                val reading = reader().read(askClusterTune = false)
                assertEquals(ClusterTuneAccess.ALLOWED, reading.clusterTune, "$device")
                assertNull(reading.settings.clocks?.tuner, "$device")
                assertNotNull(reading.settings.clocks, "$device")
            }
        }

    @Test
    fun readsNothingWithoutShizuku() =
        runTest {
            system = mapOf("performance_mode" to "0")
            val down = MapShell(failure = ShellUnavailable())
            val reading = reader(down).read(askClusterTune = false)
            assertEquals(DeviceSettings(performanceMode = "Standard"), reading.settings)
            // Once Shizuku is out of reach, Muninn stops asking it.
            assertEquals(1, down.calls.size)
        }

    @Test
    fun readsNothingTheServiceRefuses() =
        runTest {
            val old = MapShell(failure = SecurityException("refused"))
            assertEquals(DeviceSettings(), reader(old).read(askClusterTune = false).settings)
        }

    @Test
    fun saysWhereEachValueCameFrom() =
        runTest {
            system = mapOf("performance_mode" to "2")
            val raw = reader().read(askClusterTune = false).raw
            assertEquals(RawValue("performance_mode", "2", Source.ANDROID), raw.first { it.name == "performance_mode" })
            assertEquals(RawValue("fan_speed", "55", Source.SHELL), raw.first { it.name == "fan_speed" })
            val unread = reader(MapShell(failure = ShellUnavailable())).read(askClusterTune = false).raw
            assertEquals(RawValue("fan_mode", null, null), unread.first { it.name == "fan_mode" })
        }
}
