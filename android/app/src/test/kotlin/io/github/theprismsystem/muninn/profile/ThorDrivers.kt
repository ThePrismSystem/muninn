package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.DriverProperties

// Driver properties written by hand, after what the load check reports on the Thor's Adreno 740.
// The stock driver's extensions match a load check of 512.676.53 on the Thor: push descriptors and
// vertex input dynamic state, no pipeline libraries.

private const val QUALCOMM_VENDOR = 0x5143
private const val SLOTS = 1_048_576L
private const val PUSH_DESCRIPTORS = 32L

fun version(
    major: Long,
    minor: Long,
    patch: Long,
): Long = (major shl 22) or (minor shl 12) or patch

private val vulkan13 = version(1, 3, 128)

private val bindless =
    mapOf(
        "descriptorBindingSampledImageUpdateAfterBind" to true,
        "runtimeDescriptorArray" to true,
        "descriptorBindingPartiallyBound" to true,
        "shaderSampledImageArrayDynamicIndexing" to true,
    )

private val limits =
    mapOf(
        "maxPushDescriptors" to PUSH_DESCRIPTORS,
        "maxDescriptorSetUpdateAfterBindSampledImages" to SLOTS,
        "maxPerStageDescriptorUpdateAfterBindSampledImages" to SLOTS,
    )

/** The Thor's own driver, 512.676.53: push descriptors and vertex input dynamic state, no pipeline libraries. */
val thorStock =
    DriverProperties(
        driverId = 8,
        driverVersion = 0x802a4035L,
        driverName = "Qualcomm Technologies Inc. Adreno Vulkan Driver",
        driverInfo = "Driver Build: made up",
        apiVersion = vulkan13,
        vendorId = QUALCOMM_VENDOR,
        deviceId = ADRENO_740,
        deviceName = "Adreno (TM) 740",
        extensions = listOf("VK_KHR_push_descriptor", "VK_EXT_vertex_input_dynamic_state"),
        features = bindless + ("vertexInputDynamicState" to true),
        limits = limits,
    )

/** A Turnip build on the Thor: Mesa 25.3.0 with pipeline libraries and fast linking. */
val thorTurnip =
    thorStock.copy(
        driverId = 18,
        driverVersion = version(25, 3, 0),
        driverName = "turnip Mesa driver",
        deviceName = "Turnip Adreno (TM) 740",
        extensions =
            listOf(
                "VK_KHR_push_descriptor",
                "VK_EXT_vertex_input_dynamic_state",
                "VK_EXT_graphics_pipeline_library",
                "VK_KHR_pipeline_library",
            ),
        features = bindless + mapOf("vertexInputDynamicState" to true, "graphicsPipelineLibrary" to true),
        limits = limits + ("graphicsPipelineLibraryFastLinking" to 1L),
    )

/** A Qualcomm driver package from the 800 branch, loaded on the Thor. */
val qualcomm840Package = thorStock.copy(driverVersion = version(512, 840, 0))

/** A driver that offers only Vulkan 1.1. */
val old11Driver = thorStock.copy(apiVersion = version(1, 1, 0))
