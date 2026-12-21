package io.github.theprismsystem.muninn.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeanutsDriverTest {
    @Test
    fun qcomOldStopsAt512800() {
        assertTrue(qcomOld(QUALCOMM, 0x802a4035L))
        assertTrue(qcomOld(QUALCOMM, version(512, 799, 0)))
        assertFalse(qcomOld(QUALCOMM, version(512, 800, 0)))
        assertFalse(qcomOld(QUALCOMM, version(512, 840, 0)))
    }

    @Test
    fun qcomOldIsOnlyQualcomms512Branch() {
        assertFalse(qcomOld(TURNIP, 0x802a4035L))
        assertFalse(qcomOld(QUALCOMM, version(513, 676, 0)))
    }

    @Test
    fun librariesNeedTheFeatureAndFastLinking() {
        assertTrue(peanutsDriver(thorTurnip).libraries)
        val noExtension = thorTurnip.copy(extensions = thorTurnip.extensions - "VK_EXT_graphics_pipeline_library")
        assertFalse(peanutsDriver(noExtension).libraries)
        val noFeature = thorTurnip.copy(features = thorTurnip.features + ("graphicsPipelineLibrary" to false))
        assertFalse(peanutsDriver(noFeature).libraries)
        val slowLinking = thorTurnip.copy(limits = thorTurnip.limits + ("graphicsPipelineLibraryFastLinking" to 0L))
        assertFalse(peanutsDriver(slowLinking).libraries)
    }

    @Test
    fun vertexInputNeedsTheExtensionAndFeature() {
        assertTrue(peanutsDriver(thorTurnip).vertexInputDynamic)
        val noExtension = thorTurnip.copy(extensions = thorTurnip.extensions - "VK_EXT_vertex_input_dynamic_state")
        assertFalse(peanutsDriver(noExtension).vertexInputDynamic)
        val noFeature = thorTurnip.copy(features = thorTurnip.features - "vertexInputDynamicState")
        assertFalse(peanutsDriver(noFeature).vertexInputDynamic)
    }

    @Test
    fun bindlessNeedsAllFourFeatures() {
        assertEquals(1_048_256L, peanutsDriver(thorStock).bindlessSlots)
        listOf(
            "descriptorBindingSampledImageUpdateAfterBind",
            "runtimeDescriptorArray",
            "descriptorBindingPartiallyBound",
            "shaderSampledImageArrayDynamicIndexing",
        ).forEach { feature ->
            val without = thorStock.copy(features = thorStock.features + (feature to false))
            assertEquals(0L, peanutsDriver(without).bindlessSlots, feature)
        }
    }

    private fun slots(
        set: Long,
        perStage: Long,
    ) = peanutsDriver(
        thorStock.copy(
            limits =
                thorStock.limits +
                    mapOf(
                        "maxDescriptorSetUpdateAfterBindSampledImages" to set,
                        "maxPerStageDescriptorUpdateAfterBindSampledImages" to perStage,
                    ),
        ),
    ).bindlessSlots

    @Test
    fun bindlessKeepsRoomForSetZero() {
        assertEquals(499_680L, slots(500_000, 1_048_576))
        assertEquals(499_680L, slots(1_048_576, 500_000))
        assertEquals(1_048_576L, slots(4_194_304, 4_194_304))
        assertEquals(321L, slots(641, 641))
        assertEquals(320L, slots(640, 640))
        assertEquals(0L, slots(0, 0))
    }

    @Test
    fun theThorsDriversReadAsPeanutsReadsThem() {
        val stock = peanutsDriver(thorStock)
        assertEquals(
            listOf(true, false, true, false, true),
            listOf(stock.qualcomm, stock.turnip, stock.qcomOld, stock.libraries, stock.vulkan13),
        )
        assertEquals(32, stock.pushDescriptors)
        assertEquals(ADRENO_740, stock.gpu)
        val turnip = peanutsDriver(thorTurnip)
        assertEquals(
            listOf(false, true, false, true, true),
            listOf(turnip.qualcomm, turnip.turnip, turnip.qcomOld, turnip.libraries, turnip.vertexInputDynamic),
        )
        assertFalse(peanutsDriver(old11Driver).vulkan13)
        assertFalse(peanutsDriver(qualcomm840Package).qcomOld)
    }
}
