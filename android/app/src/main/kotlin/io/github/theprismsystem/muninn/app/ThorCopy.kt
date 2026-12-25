package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.ClusterTuneAccess
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.Source
import io.github.theprismsystem.muninn.results.clockText
import io.github.theprismsystem.muninn.results.megahertz
import io.github.theprismsystem.muninn.session.ClockCaps
import io.github.theprismsystem.muninn.session.DeviceSettings
import io.github.theprismsystem.muninn.session.Setting
import io.github.theprismsystem.muninn.session.SettingChange

private const val COULDNT_READ = "Couldn't read"

/** Keeps a value on the line of the word before it, so "55%" never sits alone. */
private const val NBSP = "\u00A0"
private const val FROM_ANDROID =
    "Read from Android. They drop as the Thor heats up, so they don't count as an underclock."

/** Beside the run order on the setup screen, once Muninn has read any of the Thor's settings. */
const val READ_NOTE =
    "Muninn reads your Thor's settings at the start and before each run. Keep them as they are until the session ends."
const val SET_THOR_BACK = "Set the Thor back"
const val HELD_NOTE = "The run starts once these match. Muninn checks again every few seconds."

/** "Custom · 55%" with the custom speed, else the fan setting alone; null when unread. */
fun fanText(settings: DeviceSettings): String? =
    settings.fanSetting?.let { fan -> settings.fanSpeedPercent?.let { "$fan · $it%" } ?: fan }

/** "CPU 2.02, 2.80, 2.59 GHz · GPU 550 MHz": each cluster's cap, then the GPU's when known. */
fun capsLine(caps: ClockCaps): String = clockText(caps.cpu.map { it.maxKhz }, caps.gpu?.let { megahertz(it.maxHz) })

/** The setup screen's clock caps row: its value, the notes under it, and whether it offers Use ClusterTune. */
data class CapsCopy(
    val value: String,
    val notes: List<String>,
    val askClusterTune: Boolean,
    /** Nothing could be read, so the value is set muted, like a choice not made. */
    val unread: Boolean = false,
)

private fun clusterTuneNote(
    access: ClusterTuneAccess,
    caps: ClockCaps?,
): String? =
    when (access) {
        ClusterTuneAccess.NOT_ASKED -> "ClusterTune can tell Muninn its profile. It asks you first."
        ClusterTuneAccess.PENDING -> "Allow Muninn in ClusterTune, then press Use ClusterTune again."
        ClusterTuneAccess.DENIED -> "ClusterTune said no. To use it, allow Muninn in ClusterTune."
        ClusterTuneAccess.ALLOWED ->
            when {
                caps == null -> "ClusterTune didn't answer this time."
                caps.tuner == null -> "ClusterTune didn't answer this time, so these come from Android."
                else -> null
            }
        ClusterTuneAccess.NOT_INSTALLED -> "Muninn needs Shizuku or ClusterTune to read these.".takeIf { caps == null }
    }

fun capsCopy(reading: Reading?): CapsCopy {
    val caps = reading?.settings?.clocks
    val access = reading?.clusterTune ?: ClusterTuneAccess.NOT_INSTALLED
    val (value, about) =
        when {
            caps == null -> COULDNT_READ to null
            caps.tuner != null -> caps.tuner.profile to capsLine(caps)
            access == ClusterTuneAccess.ALLOWED -> capsLine(caps) to null
            else -> capsLine(caps) to FROM_ANDROID
        }
    val ask = access in setOf(ClusterTuneAccess.NOT_ASKED, ClusterTuneAccess.PENDING, ClusterTuneAccess.DENIED)
    return CapsCopy(value, listOfNotNull(about, clusterTuneNote(access, caps)), ask, unread = caps == null)
}

/** A setting Muninn read at Start and can't read now, against what the session runs with. */
private fun unreadText(change: SettingChange): String {
    val was = change.was
    return when (change.setting) {
        Setting.PERFORMANCE -> "Muninn can't read the performance mode now. This session runs in $was."
        Setting.FAN -> "Muninn can't read the fan setting now. This session runs with $was."
        Setting.FAN_SPEED -> "Muninn can't read the fan speed now. This session runs at$NBSP$was%."
        Setting.CPU ->
            if (was.toLongOrNull() == null && was.isNotEmpty()) {
                "Muninn can't read ClusterTune's caps now. This session runs with $was."
            } else {
                "Muninn can't read ClusterTune's caps now."
            }
        Setting.GPU ->
            "Muninn can't read ClusterTune's GPU cap now. This session runs at$NBSP${megahertz(was.toLongOrNull())}."
    }
}

/** One setting that moved since Start, said as it is now against what the session runs with. */
fun changeText(change: SettingChange): String {
    val was = change.was
    val now = change.now ?: return unreadText(change)
    return when (change.setting) {
        Setting.PERFORMANCE -> "Performance mode is $now now. This session runs in $was."
        Setting.FAN -> "The fan is on $now now. This session runs with $was."
        Setting.FAN_SPEED -> "The fan is at$NBSP$now% now. This session runs at$NBSP$was%."
        Setting.CPU ->
            if (was.toLongOrNull() == null) {
                "ClusterTune's profile is $now now. This session runs with $was."
            } else {
                "ClusterTune's CPU caps have changed since the session started."
            }
        Setting.GPU ->
            "ClusterTune's GPU cap is ${megahertz(now.toLongOrNull())} now. " +
                "This session runs at$NBSP${megahertz(was.toLongOrNull())}."
    }
}

private fun sourceName(source: Source): String =
    when (source) {
        Source.ANDROID -> "Android"
        Source.SHELL -> "shell"
        Source.CLUSTERTUNE -> "ClusterTune"
    }

private fun accessName(access: ClusterTuneAccess): String =
    when (access) {
        ClusterTuneAccess.NOT_INSTALLED -> "Not installed"
        ClusterTuneAccess.NOT_ASKED -> "Not asked"
        ClusterTuneAccess.PENDING -> "Waiting for an answer"
        ClusterTuneAccess.DENIED -> "Refused"
        ClusterTuneAccess.ALLOWED -> "Allowed"
    }

/** Debug info's Thor settings: each raw value and where it came from, then what Muninn made of them. */
fun thorLines(reading: Reading?): List<DebugLine> {
    if (reading == null) return listOf(DebugLine("Thor settings", "Not read yet", mono = false))
    val settings = reading.settings
    val caps =
        settings.clocks?.let { caps -> (caps.tuner?.profile ?: "From Android") + ": " + capsLine(caps) }
    return reading.raw.map { raw ->
        DebugLine(raw.name, raw.source?.let { "${raw.value} (${sourceName(it)})" } ?: "Unread")
    } +
        listOf(
            DebugLine("ClusterTune", accessName(reading.clusterTune), mono = false),
            DebugLine("Performance mode", settings.performanceMode ?: "Unread", mono = false),
            DebugLine("Fan", fanText(settings) ?: "Unread", mono = false),
            DebugLine("Clock caps", caps ?: COULDNT_READ),
        )
}
