package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.capture.GPU_FREQUENCIES_FILE
import io.github.theprismsystem.muninn.capture.GPU_MAX_FILE
import io.github.theprismsystem.muninn.capture.LIST_CPU_POLICIES
import io.github.theprismsystem.muninn.capture.Shell
import io.github.theprismsystem.muninn.capture.ShellUnavailable
import io.github.theprismsystem.muninn.capture.THOR_SETTING_NAMES
import io.github.theprismsystem.muninn.capture.policyFile
import io.github.theprismsystem.muninn.capture.readFileCommand
import io.github.theprismsystem.muninn.capture.systemSettingCommand
import io.github.theprismsystem.muninn.session.ClockCaps
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.clusterTuneCaps
import io.github.theprismsystem.muninn.session.policyCores
import io.github.theprismsystem.muninn.session.sysfsCaps
import io.github.theprismsystem.muninn.session.thorSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Source { ANDROID, SHELL, CLUSTERTUNE }

/** One value as read, for Debug info; [source] is null when nothing could read it. */
data class RawValue(
    val name: String,
    val value: String?,
    val source: Source?,
)

data class Reading(
    val settings: DeviceSettings,
    val clusterTune: ClusterTuneAccess,
    val raw: List<RawValue> = emptyList(),
)

/** Reads the Thor's settings and clock caps. Call it only while Muninn is in front. */
fun interface SettingsReader {
    /** With [askClusterTune], calls ClusterTune even before it has let Muninn in, which opens its prompt. */
    suspend fun read(askClusterTune: Boolean): Reading
}

private const val ACCESS_PENDING = "access_pending"
private const val ACCESS_DENIED = "access_denied"

/**
 * Reads each setting directly, else through the Shizuku [shell], and the caps from ClusterTune
 * once it has let Muninn in, else from the files the shell can read.
 */
class DeviceSettingsReader(
    private val facts: DeviceFacts,
    private val system: SystemSettings,
    private val shell: Shell,
    private val clusterTune: ClusterTuneApi,
    private val grant: ClusterTuneGrant,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SettingsReader {
    override suspend fun read(askClusterTune: Boolean): Reading {
        val session = ShellSession(shell)
        val values = THOR_SETTING_NAMES.map { setting(it, session) }
        val (performance, fan, speed) = values.map { it.value }
        val raw = values.toMutableList()
        val (access, tuned) = clusterTune(askClusterTune, raw)
        val caps = tuned ?: fileCaps(session, raw)
        return Reading(thorSettings(performance, fan, speed).copy(clocks = caps), access, raw)
    }

    private suspend fun setting(
        name: String,
        session: ShellSession,
    ): RawValue {
        withContext(io) { system.get(name) }?.let { return RawValue(name, it.trim(), Source.ANDROID) }
        val output = session.run(systemSettingCommand(name))?.trim()
        return RawValue(name, output, output?.let { Source.SHELL })
    }

    private suspend fun clusterTune(
        ask: Boolean,
        raw: MutableList<RawValue>,
    ): Pair<ClusterTuneAccess, ClockCaps?> {
        val installed = withContext(io) { facts.installedVersion(listOf(CLUSTERTUNE_PACKAGE)) } != null
        return when {
            !installed -> ClusterTuneAccess.NOT_INSTALLED to null
            !ask && !grant.clusterTuneAllowed -> ClusterTuneAccess.NOT_ASKED to null
            else -> callClusterTune(raw)
        }
    }

    private suspend fun callClusterTune(raw: MutableList<RawValue>): Pair<ClusterTuneAccess, ClockCaps?> {
        val tuning = withContext(io) { call(TUNING) }
        val device = if (tuning?.ok == true) withContext(io) { call(DEVICE) } else null
        raw += RawValue(TUNING, tuning?.code, Source.CLUSTERTUNE)
        val access =
            when {
                tuning == null -> ClusterTuneAccess.NOT_INSTALLED
                tuning.code == ACCESS_PENDING -> ClusterTuneAccess.PENDING
                tuning.code == ACCESS_DENIED -> ClusterTuneAccess.DENIED
                // ClusterTune answered; another error only means it couldn't read its tuning.
                else -> ClusterTuneAccess.ALLOWED
            }
        grant.clusterTuneAllowed = access == ClusterTuneAccess.ALLOWED
        val caps =
            if (tuning?.ok == true && device?.ok == true) {
                clusterTuneCaps(tuning.data.orEmpty(), device.data.orEmpty())
            } else {
                null
            }
        return access to caps
    }

    /** A ClusterTune that throws reads as one without an API: Muninn falls back, never crashes. */
    private fun call(method: String): ClusterTuneReply? = runCatching { clusterTune.call(method) }.getOrNull()

    private suspend fun fileCaps(
        session: ShellSession,
        raw: MutableList<RawValue>,
    ): ClockCaps? {
        suspend fun file(path: String) =
            session.run(readFileCommand(path))?.also { raw += RawValue(path, it.trim(), Source.SHELL) }
        val cores = session.run(LIST_CPU_POLICIES)?.let(::policyCores).orEmpty()
        val cpu = cores.map { file(policyFile(it, "scaling_max_freq")) to file(policyFile(it, "cpuinfo_max_freq")) }
        return sysfsCaps(cpu, cores, file(GPU_MAX_FILE), file(GPU_FREQUENCIES_FILE))
    }

    private companion object {
        const val TUNING = "tuning.get"
        const val DEVICE = "device.get"
    }
}

/** One read's use of the shell: once Shizuku is out of reach or refuses, it isn't asked again. */
private class ShellSession(
    private val shell: Shell,
) {
    private var down = false

    suspend fun run(args: List<String>): String? {
        if (down) return null
        return try {
            shell.run(args)
        } catch (_: ShellUnavailable) {
            down = true
            null
        } catch (_: SecurityException) {
            down = true
            null
        }
    }
}
