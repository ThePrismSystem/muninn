package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class LoadCheckTest {
    @Test
    fun anErrorIsAFailure() {
        assertEquals(
            CheckOutcome.Fails("vkCreateInstance returned -9"),
            LoadCheck.parse("""{"error":"vkCreateInstance returned -9"}"""),
        )
    }

    @Test
    fun propertiesAreALoad() {
        val stock = (512L shl 22) or (676L shl 12) or 53
        val json =
            """
            {"driverId":8,"driverVersion":$stock,"driverName":"Qualcomm Technologies Inc. Adreno Vulkan Driver",
             "driverInfo":"Driver Build: made up","apiVersion":4206720,"vendorId":20803,"deviceId":1124403713,
             "deviceName":"Adreno (TM) 740","extensions":["VK_KHR_swapchain","VK_KHR_push_descriptor"],
             "features":{"textureCompressionBC":true,"shaderInt64":false},"limits":{"maxPushDescriptors":32}}
            """.trimIndent()
        val loads = assertIs<CheckOutcome.Loads>(LoadCheck.parse(json))
        assertEquals(8, loads.properties.driverId)
        assertEquals(stock, loads.properties.driverVersion)
        assertEquals(listOf("VK_KHR_swapchain", "VK_KHR_push_descriptor"), loads.properties.extensions)
        assertEquals(false, loads.properties.features["shaderInt64"])
        assertEquals(32L, loads.properties.limits["maxPushDescriptors"])
    }

    @Test
    fun unreadableJsonIsAFailure() {
        val unreadable = CheckOutcome.Fails("the load check answered with something unreadable")
        assertEquals(unreadable, LoadCheck.parse("{ not json"))
        assertEquals(unreadable, LoadCheck.parse("""{"driverId":8}"""))
        assertEquals(unreadable, LoadCheck.parse("[]"))
    }
}
