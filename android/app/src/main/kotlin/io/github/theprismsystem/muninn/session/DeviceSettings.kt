package io.github.theprismsystem.muninn.session

import kotlinx.serialization.Serializable

private const val MAX_FAN_PERCENT = 100

/** AYN's `performance_mode` values, as its menu names them. */
private val PERFORMANCE_VALUES = mapOf("0" to "Standard", "1" to "Performance", "2" to "High performance")

/** AYN's `fan_mode` values. 2 and 3 belong to an older fan menu the Thor doesn't show. */
private val FAN_VALUES = mapOf("1" to "Quiet", "4" to "Smart", "5" to "Sport", "6" to "Custom")
private const val CUSTOM_FAN = "Custom"

/** What Muninn read from the Thor; each is null when it couldn't be read. */
@Serializable
data class DeviceSettings(
    val performanceMode: String? = null,
    val fanSetting: String? = null,
    /** Only with the fan set to custom. */
    val fanSpeedPercent: Int? = null,
    val clocks: ClockCaps? = null,
)

// No defaults below: the submission leaves out a property equal to its default, and the
// contract needs every key of the caps.

/** Each CPU cluster's and the GPU's top clock, and the tuning app that set them, if any. */
@Serializable
data class ClockCaps(
    /** Null when read from Android's files, which move with heat and the performance mode. */
    val tuner: Tuner?,
    val cpu: List<CpuCap>,
    val gpu: GpuCap?,
)

@Serializable
data class Tuner(
    val app: String,
    val profile: String,
)

@Serializable
data class CpuCap(
    /** The cluster's first core, as cpufreq numbers its policy. */
    val firstCore: Int,
    val maxKhz: Long?,
    val stockMaxKhz: Long,
)

@Serializable
data class GpuCap(
    val maxHz: Long?,
    val stockMaxHz: Long,
)

enum class Setting { PERFORMANCE, FAN, FAN_SPEED, CPU, GPU }

/** A setting that moved since Start; [now] is null when Muninn can't read it any more. */
data class SettingChange(
    val setting: Setting,
    val was: String,
    val now: String?,
)

/** The Thor's settings from the raw values `settings get system` prints. */
fun thorSettings(
    performanceMode: String?,
    fanMode: String?,
    fanSpeed: String?,
): DeviceSettings {
    val fan = FAN_VALUES[fanMode?.trim()]
    return DeviceSettings(
        performanceMode = PERFORMANCE_VALUES[performanceMode?.trim()],
        fanSetting = fan,
        fanSpeedPercent =
            fanSpeed
                ?.trim()
                ?.toIntOrNull()
                ?.takeIf { fan == CUSTOM_FAN && it in 0..MAX_FAN_PERCENT },
    )
}

/** Whether a tuning app capped a cluster or the GPU below stock; null without a tuner or a known cap. */
fun ClockCaps.underclocked(): Boolean? {
    if (tuner == null) return null
    val known =
        cpu.mapNotNull { cap -> cap.maxKhz?.let { it to cap.stockMaxKhz } } +
            listOfNotNull(gpu?.let { cap -> cap.maxHz?.let { it to cap.stockMaxHz } })
    return if (known.isEmpty()) null else known.any { (max, stock) -> max < stock }
}

/** A change for a setting read at Start that differs now or can't be read now. */
private fun <T> change(
    setting: Setting,
    was: T?,
    now: T?,
): SettingChange? =
    when {
        was == null -> null
        now == null -> SettingChange(setting, "$was", null)
        was != now -> SettingChange(setting, "$was", "$now")
        else -> null
    }

/** One change at most for the CPU: the tuning profile, else the first cluster whose cap moved. */
private fun cpuChange(
    was: ClockCaps,
    now: ClockCaps,
): SettingChange? =
    change(Setting.CPU, was.tuner?.profile, now.tuner?.profile)
        ?: was.cpu.firstNotNullOfOrNull { cap ->
            change(Setting.CPU, cap.maxKhz, now.cpu.find { it.firstCore == cap.firstCore }?.maxKhz)
        }

/**
 * What differs from [was], the reading at Start: each setting it read that moved or can't be
 * read now. Caps count only when a tuning app gave them at Start, since Android's files move
 * with heat, and caps no tuning app gives now can't be read.
 */
fun settingChanges(
    was: DeviceSettings,
    now: DeviceSettings,
): List<SettingChange> {
    val wasCaps = was.clocks?.takeIf { it.tuner != null }
    val nowCaps = now.clocks?.takeIf { it.tuner != null }
    val caps =
        when {
            wasCaps == null -> emptyList()
            nowCaps == null -> listOf(SettingChange(Setting.CPU, wasCaps.tuner?.profile.orEmpty(), null))
            else -> listOf(cpuChange(wasCaps, nowCaps), change(Setting.GPU, wasCaps.gpu?.maxHz, nowCaps.gpu?.maxHz))
        }
    // A fan that moved off the setting read at Start has no speed to compare; its own change says so.
    val speed =
        change(Setting.FAN_SPEED, was.fanSpeedPercent, now.fanSpeedPercent).takeIf {
            was.fanSetting ==
                now.fanSetting
        }
    return listOfNotNull(
        change(Setting.PERFORMANCE, was.performanceMode, now.performanceMode),
        change(Setting.FAN, was.fanSetting, now.fanSetting),
        speed,
    ) + caps.filterNotNull()
}
