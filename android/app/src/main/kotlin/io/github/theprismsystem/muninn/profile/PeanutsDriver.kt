package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.DriverProperties

// How Peanuts Native reads a driver before it picks its paths (dm/gfx/vk_android/vka_auto.h and
// vka_dev.c at f96bf82). Peanuts' own code isn't copied; this says what it checks.

/** VkDriverId for Qualcomm's own driver. */
const val QUALCOMM = 8

/** VkDriverId for Mesa's Turnip. */
const val TURNIP = 18

/** The Thor's GPU, as VkPhysicalDeviceProperties.deviceID. */
const val ADRENO_740 = 0x43050a01

private const val QUALCOMM_512 = 512L
private const val QUALCOMM_NEW_MINOR = 800L
private const val MAJOR_SHIFT = 22
private const val MINOR_SHIFT = 12
private const val MINOR_MASK = 0x3ffL
private const val VULKAN_1_3 = (1L shl MAJOR_SHIFT) or (3L shl MINOR_SHIFT)
private const val MAX_BINDLESS_SLOTS = 1L shl 20

// Each pipeline layout holds set 0 beside the texture set: 5 stages of 64 bindings are kept for it.
private const val SET_ZERO_RESERVE = 5L * 64

/** Qualcomm's driver from the 512 branch before 512.800, which Peanuts treats as the old Qualcomm driver. */
fun qcomOld(
    driverId: Int,
    driverVersion: Long,
): Boolean =
    driverId == QUALCOMM &&
        driverVersion shr MAJOR_SHIFT == QUALCOMM_512 &&
        (driverVersion shr MINOR_SHIFT) and MINOR_MASK < QUALCOMM_NEW_MINOR

/** What Peanuts reads from a driver. */
data class PeanutsDriver(
    val qualcomm: Boolean,
    val turnip: Boolean,
    val qcomOld: Boolean,
    val gpu: Int,
    val version: Long,
    val vulkan13: Boolean,
    /** Graphics pipeline libraries with fast linking. */
    val libraries: Boolean,
    val vertexInputDynamic: Boolean,
    val pushDescriptors: Int,
    /** Slots Peanuts gives its update-after-bind texture set (vka_tex.c), or 0 when the driver can't make one. */
    val bindlessSlots: Long,
)

fun peanutsDriver(p: DriverProperties): PeanutsDriver {
    fun feature(name: String) = p.features[name] == true

    fun limit(name: String) = p.limits[name] ?: 0L
    val bindless =
        feature("descriptorBindingSampledImageUpdateAfterBind") &&
            feature("runtimeDescriptorArray") &&
            feature("descriptorBindingPartiallyBound") &&
            feature("shaderSampledImageArrayDynamicIndexing")
    return PeanutsDriver(
        qualcomm = p.driverId == QUALCOMM,
        turnip = p.driverId == TURNIP,
        qcomOld = qcomOld(p.driverId, p.driverVersion),
        gpu = p.deviceId,
        version = p.driverVersion,
        vulkan13 = p.apiVersion >= VULKAN_1_3,
        libraries =
            "VK_EXT_graphics_pipeline_library" in p.extensions &&
                feature("graphicsPipelineLibrary") &&
                limit("graphicsPipelineLibraryFastLinking") == 1L,
        vertexInputDynamic = "VK_EXT_vertex_input_dynamic_state" in p.extensions && feature("vertexInputDynamicState"),
        pushDescriptors = if ("VK_KHR_push_descriptor" in p.extensions) limit("maxPushDescriptors").toInt() else 0,
        bindlessSlots =
            if (bindless) {
                textureSlots(
                    minOf(
                        limit("maxDescriptorSetUpdateAfterBindSampledImages"),
                        limit("maxPerStageDescriptorUpdateAfterBindSampledImages"),
                    ),
                )
            } else {
                0L
            },
    )
}

private fun textureSlots(limit: Long): Long {
    val head = if (limit > 2 * SET_ZERO_RESERVE) limit - SET_ZERO_RESERVE else limit / 2
    return minOf(MAX_BINDLESS_SLOTS, head)
}
