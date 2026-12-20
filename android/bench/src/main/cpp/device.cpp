// The device: its window surface and the Vulkan features the work asks for. A work that asks for
// nothing new gets the device the plain frame always had; a driver without something the work
// needs fails the visit by name before anything is drawn.

#include <algorithm>
#include <cstring>
#include <string>
#include <vector>

#include "renderer_state.h"

using namespace render;

namespace {

[[noreturn]] void lacks(const std::string &what) { throw Failure{"the driver doesn't offer " + what}; }

bool offers(const std::vector<VkExtensionProperties> &offered, const char *name) {
    return std::any_of(offered.begin(), offered.end(), [name](const VkExtensionProperties &extension) {
        return std::strcmp(extension.extensionName, name) == 0;
    });
}

// Turns [enable] on, or fails naming [name] when the driver doesn't offer it.
void want(VkBool32 offered, VkBool32 &enable, const char *name) {
    if (!offered)
        lacks(name);
    enable = VK_TRUE;
}

} // namespace

void Renderer::State::createDevice(ANativeWindow *window) {
    VkAndroidSurfaceCreateInfoKHR surfaceInfo{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
    surfaceInfo.window = window;
    check(vk.vkCreateAndroidSurfaceKHR(instance, &surfaceInfo, nullptr, &surface), "vkCreateAndroidSurfaceKHR");
    cleanup.push_back([this] { vk.vkDestroySurfaceKHR(instance, surface, nullptr); });
    VkBool32 presents = VK_FALSE;
    vk.vkGetPhysicalDeviceSurfaceSupportKHR(gpu, family, surface, &presents);
    if (!presents)
        throw Failure{"the driver's graphics queue can't show the window"};

    VkFormatProperties format{};
    vk.vkGetPhysicalDeviceFormatProperties(gpu, kTextureFormat, &format);
    if (!(format.optimalTilingFeatures & VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT))
        throw Failure{"the driver has no ASTC textures"};
    // The lighting pass samples the depth buffer and the shadow map.
    constexpr VkFormatFeatureFlags depthFeatures =
        VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
    vk.vkGetPhysicalDeviceFormatProperties(gpu, kDepthFormat, &format);
    if ((format.optimalTilingFeatures & depthFeatures) != depthFeatures)
        throw Failure{"the driver has no 32-bit depth buffer it can sample"};

    const bool dynamicRendering = work.renderApi == kDynamicRendering;
    const bool barriers2 = dynamicRendering || work.barriers > 0;
    const bool timeline = work.sync != kFenceSync;
    const bool bindless = work.bindlessSlots > 0;
    const bool push = work.descriptors == kPushDescriptors;
    const bool vertexInput = work.vertexInput == kDynamicVertexInput;
    const bool libraries = work.pipelineLibraries != 0;
    // Vulkan 1.3's core dynamic state (cull, depth, stencil, topology, bias, discard, restart).
    const bool needs13 = barriers2 || work.dynamicState != 0;
    const bool needs12 = timeline || bindless;
    const bool extended = needs12 || needs13 || vertexInput || libraries;
    if (needs13 && apiVersion < VK_API_VERSION_1_3)
        lacks("Vulkan 1.3");
    if (needs12 && apiVersion < VK_API_VERSION_1_2)
        lacks("Vulkan 1.2");

    uint32_t count = 0;
    vk.vkEnumerateDeviceExtensionProperties(gpu, nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> offered(count);
    vk.vkEnumerateDeviceExtensionProperties(gpu, nullptr, &count, offered.data());
    std::vector<const char *> extensions = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
    auto require = [&](const char *name) {
        if (!offers(offered, name))
            lacks(name);
        extensions.push_back(name);
    };
    if (push)
        require(VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME);
    if (vertexInput)
        require(VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME);
    if (libraries) {
        require(VK_KHR_PIPELINE_LIBRARY_EXTENSION_NAME);
        require(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME);
    }
    if (extended && (vk.vkGetPhysicalDeviceFeatures2 == nullptr || vk.vkGetPhysicalDeviceProperties2 == nullptr))
        lacks("vkGetPhysicalDeviceFeatures2");

    // What the driver offers, asked only for the structures the work needs.
    VkPhysicalDeviceFeatures2 has{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
    VkPhysicalDeviceVulkan12Features has12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
    VkPhysicalDeviceVulkan13Features has13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES};
    VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT hasVertexInput{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_INPUT_DYNAMIC_STATE_FEATURES_EXT};
    VkPhysicalDeviceGraphicsPipelineLibraryFeaturesEXT hasLibraries{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_GRAPHICS_PIPELINE_LIBRARY_FEATURES_EXT};
    // And the same structures, with only what the work uses turned on.
    VkPhysicalDeviceFeatures2 enable{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
    VkPhysicalDeviceVulkan12Features enable12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
    VkPhysicalDeviceVulkan13Features enable13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES};
    VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT enableVertexInput{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_INPUT_DYNAMIC_STATE_FEATURES_EXT};
    VkPhysicalDeviceGraphicsPipelineLibraryFeaturesEXT enableLibraries{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_GRAPHICS_PIPELINE_LIBRARY_FEATURES_EXT};
    void **hasNext = &has.pNext;
    void **enableNext = &enable.pNext;
    auto link = [&](void *offeredPart, void **offeredPartNext, void *enabledPart, void **enabledPartNext) {
        *hasNext = offeredPart;
        hasNext = offeredPartNext;
        *enableNext = enabledPart;
        enableNext = enabledPartNext;
    };
    if (needs12)
        link(&has12, &has12.pNext, &enable12, &enable12.pNext);
    if (needs13)
        link(&has13, &has13.pNext, &enable13, &enable13.pNext);
    if (vertexInput)
        link(&hasVertexInput, &hasVertexInput.pNext, &enableVertexInput, &enableVertexInput.pNext);
    if (libraries)
        link(&hasLibraries, &hasLibraries.pNext, &enableLibraries, &enableLibraries.pNext);
    if (extended)
        vk.vkGetPhysicalDeviceFeatures2(gpu, &has);
    else
        vk.vkGetPhysicalDeviceFeatures(gpu, &has.features);

    enable.features.textureCompressionASTC_LDR = VK_TRUE;
    if (timeline)
        want(has12.timelineSemaphore, enable12.timelineSemaphore, "timelineSemaphore");
    if (bindless) {
        want(has.features.shaderSampledImageArrayDynamicIndexing,
             enable.features.shaderSampledImageArrayDynamicIndexing, "shaderSampledImageArrayDynamicIndexing");
        want(has12.descriptorBindingSampledImageUpdateAfterBind, enable12.descriptorBindingSampledImageUpdateAfterBind,
             "descriptorBindingSampledImageUpdateAfterBind");
        want(has12.runtimeDescriptorArray, enable12.runtimeDescriptorArray, "runtimeDescriptorArray");
        want(has12.descriptorBindingPartiallyBound, enable12.descriptorBindingPartiallyBound,
             "descriptorBindingPartiallyBound");
        VkPhysicalDeviceDescriptorIndexingProperties indexing{
            VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DESCRIPTOR_INDEXING_PROPERTIES};
        VkPhysicalDeviceProperties2 properties2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2};
        properties2.pNext = &indexing;
        vk.vkGetPhysicalDeviceProperties2(gpu, &properties2);
        uint32_t slots = std::min(indexing.maxDescriptorSetUpdateAfterBindSampledImages,
                                  indexing.maxPerStageDescriptorUpdateAfterBindSampledImages);
        if (static_cast<uint32_t>(work.bindlessSlots) > slots)
            lacks(std::to_string(work.bindlessSlots) + " update-after-bind textures, only " + std::to_string(slots));
    }
    if (dynamicRendering)
        want(has13.dynamicRendering, enable13.dynamicRendering, "dynamicRendering");
    if (barriers2)
        want(has13.synchronization2, enable13.synchronization2, "synchronization2");
    if (vertexInput)
        want(hasVertexInput.vertexInputDynamicState, enableVertexInput.vertexInputDynamicState,
             "vertexInputDynamicState");
    if (libraries)
        want(hasLibraries.graphicsPipelineLibrary, enableLibraries.graphicsPipelineLibrary, "graphicsPipelineLibrary");

    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = family;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    VkDeviceCreateInfo info{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    info.queueCreateInfoCount = 1;
    info.pQueueCreateInfos = &queueInfo;
    info.enabledExtensionCount = static_cast<uint32_t>(extensions.size());
    info.ppEnabledExtensionNames = extensions.data();
    if (extended)
        info.pNext = &enable;
    else
        info.pEnabledFeatures = &enable.features;
    check(vk.vkCreateDevice(gpu, &info, nullptr, &device), "vkCreateDevice");
    vk.vkDestroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(vk.vkGetDeviceProcAddr(device, "vkDestroyDevice"));
    if (vk.vkDestroyDevice == nullptr)
        throw Failure{"the driver has no vkDestroyDevice"};
    cleanup.push_back([this] { vk.vkDestroyDevice(device, nullptr); });
    vk.loadDevice(device);
    vk.vkGetDeviceQueue(device, family, 0, &queue);
    if (dynamicRendering && (vk.vkCmdBeginRendering == nullptr || vk.vkCmdEndRendering == nullptr))
        throw Failure{"the driver has no vkCmdBeginRendering"};
    if (barriers2 && vk.vkCmdPipelineBarrier2 == nullptr)
        throw Failure{"the driver has no vkCmdPipelineBarrier2"};
    if (work.dynamicState != 0) {
        const std::pair<const void *, const char *> setters[] = {
            {reinterpret_cast<const void *>(vk.vkCmdSetCullMode), "vkCmdSetCullMode"},
            {reinterpret_cast<const void *>(vk.vkCmdSetFrontFace), "vkCmdSetFrontFace"},
            {reinterpret_cast<const void *>(vk.vkCmdSetPrimitiveTopology), "vkCmdSetPrimitiveTopology"},
            {reinterpret_cast<const void *>(vk.vkCmdSetDepthTestEnable), "vkCmdSetDepthTestEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetDepthWriteEnable), "vkCmdSetDepthWriteEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetDepthCompareOp), "vkCmdSetDepthCompareOp"},
            {reinterpret_cast<const void *>(vk.vkCmdSetDepthBoundsTestEnable), "vkCmdSetDepthBoundsTestEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetStencilTestEnable), "vkCmdSetStencilTestEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetStencilOp), "vkCmdSetStencilOp"},
            {reinterpret_cast<const void *>(vk.vkCmdSetDepthBiasEnable), "vkCmdSetDepthBiasEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetRasterizerDiscardEnable), "vkCmdSetRasterizerDiscardEnable"},
            {reinterpret_cast<const void *>(vk.vkCmdSetPrimitiveRestartEnable), "vkCmdSetPrimitiveRestartEnable"},
        };
        for (const auto &[function, name] : setters)
            if (function == nullptr)
                throw Failure{std::string("the driver has no ") + name};
    }
    if (vertexInput && vk.vkCmdSetVertexInputEXT == nullptr)
        throw Failure{"the driver has no vkCmdSetVertexInputEXT"};
    if (timeline && (vk.vkWaitSemaphores == nullptr || vk.vkSignalSemaphore == nullptr))
        throw Failure{"the driver has no vkWaitSemaphores"};
    if (push && vk.vkCmdPushDescriptorSetKHR == nullptr)
        throw Failure{"the driver has no vkCmdPushDescriptorSetKHR"};

    if (static_cast<uint32_t>(work.uniformBytes) > properties.limits.maxUniformBufferRange)
        throw Failure{"the driver's uniform buffers hold at most " +
                      std::to_string(properties.limits.maxUniformBufferRange) + " bytes"};
}
