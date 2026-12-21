package io.github.theprismsystem.muninn.results

import java.util.Locale

private const val KHZ_PER_GHZ = 1_000_000.0
private const val HZ_PER_MHZ = 1_000_000L

/** What a clock cap reads as when it couldn't be read. */
private const val UNREAD = "unread"

private fun gigahertz(khz: Long?): String = khz?.let { "%.2f".format(Locale.ROOT, it / KHZ_PER_GHZ) } ?: UNREAD

internal fun megahertz(hz: Long?): String = hz?.let { "${it / HZ_PER_MHZ}${NBSP}MHz" } ?: UNREAD

/** "2.02, 2.80, 2.59 GHz": each CPU cluster's cap. */
internal fun clusterText(cpuKhz: List<Long?>): String = cpuKhz.joinToString(", ") { gigahertz(it) } + "${NBSP}GHz"

/** "CPU 2.02, 2.80, 2.59 GHz · GPU 550 MHz": each cluster's cap, then the GPU's when there is one. */
internal fun clockText(
    cpuKhz: List<Long?>,
    gpu: String?,
): String {
    val cpu = "CPU ${clusterText(cpuKhz)}"
    return gpu?.let { "$cpu · GPU $it" } ?: cpu
}
