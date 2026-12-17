package io.github.theprismsystem.muninn.session

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val CLUSTERTUNE = "clustertune"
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
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    return replies?.let { (tuned, stock) -> clusterTuneCaps(tuned, stock) }
}

private fun clusterTuneCaps(
    tuned: TuningReply,
    stock: DeviceReply,
): ClockCaps? {
    val cpu =
        tuned.cpu.mapNotNull { cluster ->
            stock.cpu.find { it.id == cluster.id }?.let {
                CpuCap(cluster.id, cap(cluster.maxKhz, it.stockMaxKhz), it.stockMaxKhz)
            }
        }
    val gpu = stock.gpu?.let { GpuCap(cap(tuned.gpu?.maxHz, it.stockMaxHz), it.stockMaxHz) }
    return if (cpu.isEmpty()) null else ClockCaps(Tuner(CLUSTERTUNE, publishable(tuned.profile.name)), cpu, gpu)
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
    return if (clusters.isEmpty()) null else ClockCaps(null, clusters, gpu)
}

/** The first core of each cpufreq policy in an `ls` of the cpufreq folder. */
fun policyCores(listing: String): List<Int> =
    listing
        .lines()
        .mapNotNull { POLICY.find(it.trim()) }
        .map { it.groupValues[1].toInt() }
        .sorted()
