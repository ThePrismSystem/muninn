package io.github.theprismsystem.muninn.session

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val CLUSTERTUNE = "clustertune"

/** ClusterTune's profile that caps nothing, and the prefix of the profiles it ships. */
private const val STOCK_PROFILE_ID = "virtual_stock"
private const val BUNDLED_PREFIX = "bundled_"
private const val STOCK = "Stock"
private const val CUSTOM = "Custom"

/** The contract's limits on a cluster's first core and on how many clusters a session names. */
private val CORES = 0..15
private const val MAX_CLUSTERS = 8
private val format = Json { ignoreUnknownKeys = true }
private val POLICY = Regex("^policy(\\d{1,2})$")

@Serializable
private class TuningReply(
    val profile: Profile,
    val cpu: List<TunedCpu>,
    val gpu: TunedGpu? = null,
)

@Serializable
private class Profile(
    val id: String,
    val name: String,
)

@Serializable
private class TunedCpu(
    val id: Int,
    @SerialName("max_khz") val maxKhz: Long? = null,
)

@Serializable
private class TunedGpu(
    @SerialName("max_hz") val maxHz: Long? = null,
)

@Serializable
private class DeviceReply(
    /** False when ClusterTune can't apply a profile, so its tuning isn't what the Thor runs. */
    val available: Boolean = true,
    val cpu: List<DeviceCpu> = emptyList(),
    val gpu: DeviceGpu? = null,
)

@Serializable
private class DeviceCpu(
    val id: Int,
    @SerialName("stock_max_khz") val stockMaxKhz: Long,
)

@Serializable
private class DeviceGpu(
    @SerialName("stock_max_hz") val stockMaxHz: Long,
)

/** A cap above its stock maximum, which the contract refuses, counts as unread. */
private fun cap(
    max: Long?,
    stock: Long,
): Long? = max?.takeIf { it in 1..stock }

/**
 * The caps ClusterTune set, from the `data` of its `tuning.get` and `device.get` replies; null
 * when either can't be read or no cluster has a stock maximum.
 */
fun clusterTuneCaps(
    tuning: String,
    device: String,
): ClockCaps? {
    val replies =
        try {
            format.decodeFromString<TuningReply>(tuning) to format.decodeFromString<DeviceReply>(device)
        } catch (_: SerializationException) {
            // A missing key and JSON that doesn't parse both throw SerializationException.
            null
        }
    return replies?.let { (tuned, stock) -> clusterTuneCaps(tuned, stock) }
}

/**
 * The profile's name as Muninn publishes it: ClusterTune's own names, and "Custom" for one the
 * owner made, whose name they typed.
 */
private fun profileName(profile: Profile): String =
    when {
        profile.id == STOCK_PROFILE_ID -> STOCK
        profile.id.startsWith(BUNDLED_PREFIX) -> publishable(profile.name)
        else -> CUSTOM
    }

/**
 * Caps as the contract takes them: clusters whose first core is a real core, each once and at
 * most [MAX_CLUSTERS] of them, or null when none is left.
 */
private fun clockCaps(
    tuner: Tuner?,
    cpu: List<CpuCap>,
    gpu: GpuCap?,
): ClockCaps? =
    cpu
        .filter { it.firstCore in CORES }
        .distinctBy { it.firstCore }
        .take(MAX_CLUSTERS)
        .takeIf { it.isNotEmpty() }
        ?.let { ClockCaps(tuner, it, gpu) }

private fun clusterTuneCaps(
    tuned: TuningReply,
    device: DeviceReply,
): ClockCaps? {
    // The Stock profile caps nothing, so its caps are the stock maxima however the clocks read now.
    val stock = tuned.profile.id == STOCK_PROFILE_ID
    val cpu =
        tuned.cpu.mapNotNull { cluster ->
            device.cpu.find { it.id == cluster.id && it.stockMaxKhz > 0 }?.let {
                val max = if (stock) it.stockMaxKhz else cluster.maxKhz
                CpuCap(cluster.id, cap(max, it.stockMaxKhz), it.stockMaxKhz)
            }
        }
    val gpu =
        device.gpu?.takeIf { it.stockMaxHz > 0 }?.let {
            GpuCap(cap(if (stock) it.stockMaxHz else tuned.gpu?.maxHz, it.stockMaxHz), it.stockMaxHz)
        }
    return if (device.available) clockCaps(Tuner(CLUSTERTUNE, profileName(tuned.profile)), cpu, gpu) else null
}

private fun number(text: String?): Long? = text?.trim()?.toLongOrNull()?.takeIf { it > 0 }

/**
 * The caps in Android's cpufreq and kgsl files, as `cat` printed them, errors included: each
 * pair in [cpu] is a policy's `scaling_max_freq` and `cpuinfo_max_freq`, for the clusters
 * starting at [cpuFirstCores]. A cluster with no readable stock maximum is left out, and the
 * GPU's stock is its fastest available frequency.
 */
fun sysfsCaps(
    cpu: List<Pair<String?, String?>>,
    cpuFirstCores: List<Int>,
    gpuMax: String?,
    gpuFrequencies: String?,
): ClockCaps? {
    val clusters =
        cpu.zip(cpuFirstCores).mapNotNull { (files, core) ->
            number(files.second)?.let { CpuCap(core, cap(number(files.first), it), it) }
        }
    val gpuStock = gpuFrequencies?.split(Regex("\\s+"))?.mapNotNull(::number)?.maxOrNull()
    val gpu = gpuStock?.let { GpuCap(cap(number(gpuMax), it), it) }
    return clockCaps(null, clusters, gpu)
}

/** The first core of each cpufreq policy in an `ls` of the cpufreq folder. */
fun policyCores(listing: String): List<Int> =
    listing
        .lines()
        .mapNotNull { POLICY.find(it.trim()) }
        .map { it.groupValues[1].toInt() }
        .sorted()
