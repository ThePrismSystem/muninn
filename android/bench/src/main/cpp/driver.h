// Opening a Vulkan driver, the phone's own or a custom one, and describing it as JSON. Both the
// load check and the renderer use these.
#pragma once

#include <string>
#include <vector>

#include "vulkan_table.h"

/** A step that failed, in words the owner sees. */
struct Failure {
    std::string reason;
};

std::string called(const char *call, VkResult result);

/** text as a JSON string, quotes included. */
std::string quoted(const std::string &text);

/**
 * Opens libvulkan.so when driverDir is null, else the custom driver in driverDir through
 * libadrenotools. Throws Failure.
 */
void *openVulkan(const char *nativeLibDir, const char *tmpDir, const char *driverDir, const char *libraryName);

/** The driver's vkGetInstanceProcAddr. Throws Failure. */
PFN_vkGetInstanceProcAddr instanceProcAddr(void *library);

/** The highest Vulkan version the instance may ask for: what the driver offers, up to 1.3. */
uint32_t instanceVersion(PFN_vkGetInstanceProcAddr gipa);

/** What a driver says about itself, as the load check reports it. */
struct DriverFacts {
    std::string json;
    bool astc = false;
    uint32_t graphicsFamily = 0;
};

/** Describes gpu. version is the instance's API version. Throws Failure. */
DriverFacts describeDriver(PFN_vkGetInstanceProcAddr gipa, VkInstance instance, VkPhysicalDevice gpu, uint32_t version);

/** The instance's first GPU. Throws Failure. */
VkPhysicalDevice firstGpu(PFN_vkGetInstanceProcAddr gipa, VkInstance instance);
