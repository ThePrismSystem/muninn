#include "driver.h"

#include <dlfcn.h>

#include <algorithm>
#include <cstdio>
#include <utility>

#ifdef MUNINN_ADRENOTOOLS
#include <adrenotools/driver.h>
#endif

namespace {

std::string dlText() {
    const char *error = dlerror();
    return error != nullptr ? error : "no reason given";
}

template <typename T> T load(PFN_vkGetInstanceProcAddr gipa, VkInstance instance, const char *name) {
    auto function = reinterpret_cast<T>(gipa(instance, name));
    if (function == nullptr)
        throw Failure{std::string("the driver has no ") + name};
    return function;
}

std::string json(const VkPhysicalDeviceProperties &properties, const VkPhysicalDeviceDriverProperties &driver,
                 const std::vector<std::string> &extensions, const std::vector<std::pair<const char *, bool>> &features,
                 const std::vector<std::pair<const char *, long long>> &limits) {
    std::string out = "{";
    out += "\"driverId\":" + std::to_string(static_cast<int>(driver.driverID));
    out += ",\"driverVersion\":" + std::to_string(properties.driverVersion);
    out += ",\"driverName\":" + quoted(driver.driverName);
    out += ",\"driverInfo\":" + quoted(driver.driverInfo);
    out += ",\"apiVersion\":" + std::to_string(properties.apiVersion);
    out += ",\"vendorId\":" + std::to_string(properties.vendorID);
    out += ",\"deviceId\":" + std::to_string(properties.deviceID);
    out += ",\"deviceName\":" + quoted(properties.deviceName);
    out += ",\"extensions\":[";
    for (size_t i = 0; i < extensions.size(); ++i)
        out += (i > 0 ? "," : "") + quoted(extensions[i]);
    out += "],\"features\":{";
    for (size_t i = 0; i < features.size(); ++i) {
        out += (i > 0 ? "," : "") + quoted(features[i].first) + ":" + (features[i].second ? "true" : "false");
    }
    out += "},\"limits\":{";
    for (size_t i = 0; i < limits.size(); ++i) {
        out += (i > 0 ? "," : "") + quoted(limits[i].first) + ":" + std::to_string(limits[i].second);
    }
    return out + "}}";
}

} // namespace

void Vk::loadInstance(VkInstance instance) {
#define MUNINN_LOAD(name) name = load<PFN_##name>(vkGetInstanceProcAddr, instance, #name);
    MUNINN_INSTANCE_FUNCTIONS(MUNINN_LOAD)
#undef MUNINN_LOAD
#define MUNINN_LOAD_OPTIONAL(name) name = reinterpret_cast<PFN_##name>(vkGetInstanceProcAddr(instance, #name));
    MUNINN_OPTIONAL_INSTANCE_FUNCTIONS(MUNINN_LOAD_OPTIONAL)
#undef MUNINN_LOAD_OPTIONAL
}

void Vk::loadDevice(VkDevice device) {
#define MUNINN_LOAD(name)                                                                                              \
    name = reinterpret_cast<PFN_##name>(vkGetDeviceProcAddr(device, #name));                                           \
    if (name == nullptr)                                                                                               \
        throw Failure{"the driver has no " #name};
    MUNINN_DEVICE_FUNCTIONS(MUNINN_LOAD)
#undef MUNINN_LOAD
#define MUNINN_LOAD_OPTIONAL(name) name = reinterpret_cast<PFN_##name>(vkGetDeviceProcAddr(device, #name));
    MUNINN_OPTIONAL_DEVICE_FUNCTIONS(MUNINN_LOAD_OPTIONAL)
#undef MUNINN_LOAD_OPTIONAL
}

std::string called(const char *call, VkResult result) {
    return std::string(call) + " returned " + std::to_string(static_cast<int>(result));
}

std::string quoted(const std::string &text) {
    std::string out = "\"";
    for (unsigned char c : text) {
        switch (c) {
        case '"':
            out += "\\\"";
            break;
        case '\\':
            out += "\\\\";
            break;
        case '\n':
            out += "\\n";
            break;
        default:
            if (c < 0x20) {
                char escaped[8];
                std::snprintf(escaped, sizeof escaped, "\\u%04x", c);
                out += escaped;
            } else {
                out += static_cast<char>(c);
            }
        }
    }
    return out + "\"";
}

void *openVulkan(const char *nativeLibDir, const char *tmpDir, const char *driverDir, const char *libraryName) {
    if (driverDir == nullptr) {
        void *lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
        if (lib == nullptr)
            throw Failure{"the phone's Vulkan library didn't open: " + dlText()};
        return lib;
    }
#ifdef MUNINN_ADRENOTOOLS
    // libadrenotools joins the folder and the library name, so the folder needs its slash.
    std::string folder = std::string(driverDir) + "/";
    void *lib = adrenotools_open_libvulkan(RTLD_NOW | RTLD_LOCAL, ADRENOTOOLS_DRIVER_CUSTOM, tmpDir, nativeLibDir,
                                           folder.c_str(), libraryName, nullptr, nullptr);
    if (lib == nullptr)
        throw Failure{"the driver didn't open: " + dlText()};
    return lib;
#else
    (void)nativeLibDir;
    (void)tmpDir;
    (void)libraryName;
    throw Failure{"custom drivers load only on an arm64 Adreno phone"};
#endif
}

PFN_vkGetInstanceProcAddr instanceProcAddr(void *library) {
    auto gipa = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(library, "vkGetInstanceProcAddr"));
    if (gipa == nullptr)
        throw Failure{"the driver has no vkGetInstanceProcAddr"};
    return gipa;
}

uint32_t instanceVersion(PFN_vkGetInstanceProcAddr gipa) {
    uint32_t available = VK_API_VERSION_1_0;
    auto enumerateVersion =
        reinterpret_cast<PFN_vkEnumerateInstanceVersion>(gipa(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    if (enumerateVersion != nullptr)
        enumerateVersion(&available);
    return std::min(available, static_cast<uint32_t>(VK_API_VERSION_1_3));
}

VkPhysicalDevice firstGpu(PFN_vkGetInstanceProcAddr gipa, VkInstance instance) {
    auto enumerateDevices = load<PFN_vkEnumeratePhysicalDevices>(gipa, instance, "vkEnumeratePhysicalDevices");
    uint32_t count = 0;
    VkResult result = enumerateDevices(instance, &count, nullptr);
    if (result != VK_SUCCESS)
        throw Failure{called("vkEnumeratePhysicalDevices", result)};
    if (count == 0)
        throw Failure{"the driver found no GPU"};
    std::vector<VkPhysicalDevice> gpus(count);
    enumerateDevices(instance, &count, gpus.data());
    return gpus[0];
}

DriverFacts describeDriver(PFN_vkGetInstanceProcAddr gipa, VkInstance instance, VkPhysicalDevice gpu,
                           uint32_t version) {
    auto enumerateExtensions =
        load<PFN_vkEnumerateDeviceExtensionProperties>(gipa, instance, "vkEnumerateDeviceExtensionProperties");
    uint32_t extensionCount = 0;
    enumerateExtensions(gpu, nullptr, &extensionCount, nullptr);
    std::vector<VkExtensionProperties> extensionProperties(extensionCount);
    enumerateExtensions(gpu, nullptr, &extensionCount, extensionProperties.data());
    std::vector<std::string> extensions;
    for (const auto &extension : extensionProperties)
        extensions.emplace_back(extension.extensionName);
    auto has = [&](const char *name) {
        return std::find(extensions.begin(), extensions.end(), name) != extensions.end();
    };

    auto getProperties = load<PFN_vkGetPhysicalDeviceProperties>(gipa, instance, "vkGetPhysicalDeviceProperties");
    VkPhysicalDeviceProperties basic{};
    getProperties(gpu, &basic);
    version = std::min(basic.apiVersion, version);

    VkPhysicalDeviceDriverProperties driver{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
    VkPhysicalDeviceSubgroupProperties subgroup{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_PROPERTIES};
    VkPhysicalDevicePushDescriptorPropertiesKHR push{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PUSH_DESCRIPTOR_PROPERTIES_KHR};
    VkPhysicalDeviceGraphicsPipelineLibraryPropertiesEXT library{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_GRAPHICS_PIPELINE_LIBRARY_PROPERTIES_EXT};
    VkPhysicalDeviceDescriptorIndexingProperties indexing{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DESCRIPTOR_INDEXING_PROPERTIES};
    VkPhysicalDeviceGraphicsPipelineLibraryFeaturesEXT libraryFeatures{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_GRAPHICS_PIPELINE_LIBRARY_FEATURES_EXT};
    VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT vertexInput{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_INPUT_DYNAMIC_STATE_FEATURES_EXT};
    VkPhysicalDeviceProperties2 properties{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2};
    VkPhysicalDeviceFeatures2 features{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
    VkPhysicalDeviceVulkan12Features features12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
    VkPhysicalDeviceVulkan13Features features13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES};
    bool v12 = version >= VK_API_VERSION_1_2;
    bool v13 = version >= VK_API_VERSION_1_3;
    if (version >= VK_API_VERSION_1_1) {
        void **next = &properties.pNext;
        if (v12 || has(VK_KHR_DRIVER_PROPERTIES_EXTENSION_NAME)) {
            *next = &driver;
            next = &driver.pNext;
        }
        *next = &subgroup;
        next = &subgroup.pNext;
        if (has(VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME)) {
            *next = &push;
            next = &push.pNext;
        }
        if (has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME)) {
            *next = &library;
            next = &library.pNext;
        }
        if (v12)
            *next = &indexing;
        load<PFN_vkGetPhysicalDeviceProperties2>(gipa, instance, "vkGetPhysicalDeviceProperties2")(gpu, &properties);
        next = &features.pNext;
        if (v12) {
            *next = &features12;
            next = &features12.pNext;
            if (v13) {
                *next = &features13;
                next = &features13.pNext;
            }
        }
        if (has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME)) {
            *next = &libraryFeatures;
            next = &libraryFeatures.pNext;
        }
        if (has(VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME))
            *next = &vertexInput;
        load<PFN_vkGetPhysicalDeviceFeatures2>(gipa, instance, "vkGetPhysicalDeviceFeatures2")(gpu, &features);
    } else {
        properties.properties = basic;
        load<PFN_vkGetPhysicalDeviceFeatures>(gipa, instance, "vkGetPhysicalDeviceFeatures")(gpu, &features.features);
    }

    const VkPhysicalDeviceFeatures &core = features.features;
    std::vector<std::pair<const char *, bool>> featureList = {
        {"textureCompressionBC", core.textureCompressionBC},
        {"textureCompressionASTC_LDR", core.textureCompressionASTC_LDR},
        {"shaderInt64", core.shaderInt64},
        {"shaderFloat64", core.shaderFloat64},
        {"geometryShader", core.geometryShader},
        {"tessellationShader", core.tessellationShader},
        {"multiDrawIndirect", core.multiDrawIndirect},
        {"shaderFloat16", v12 && features12.shaderFloat16},
        {"descriptorIndexing", v12 && features12.descriptorIndexing},
        {"timelineSemaphore", v12 && features12.timelineSemaphore},
        {"bufferDeviceAddress", v12 && features12.bufferDeviceAddress},
        {"dynamicRendering", v13 && features13.dynamicRendering},
        {"synchronization2", v13 && features13.synchronization2},
        {"maintenance4", v13 && features13.maintenance4},
        {"descriptorBindingSampledImageUpdateAfterBind",
         v12 && features12.descriptorBindingSampledImageUpdateAfterBind},
        {"runtimeDescriptorArray", v12 && features12.runtimeDescriptorArray},
        {"descriptorBindingPartiallyBound", v12 && features12.descriptorBindingPartiallyBound},
        {"shaderSampledImageArrayDynamicIndexing", core.shaderSampledImageArrayDynamicIndexing},
        {"graphicsPipelineLibrary",
         has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME) && libraryFeatures.graphicsPipelineLibrary},
        {"vertexInputDynamicState",
         has(VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME) && vertexInput.vertexInputDynamicState},
    };
    std::vector<std::pair<const char *, long long>> limitList = {
        {"maxPushDescriptors", has(VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME) ? push.maxPushDescriptors : 0},
        {"subgroupSize", subgroup.subgroupSize},
        {"maxBoundDescriptorSets", properties.properties.limits.maxBoundDescriptorSets},
        {"graphicsPipelineLibraryFastLinking",
         has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME) && library.graphicsPipelineLibraryFastLinking ? 1 : 0},
        {"maxDescriptorSetUpdateAfterBindSampledImages",
         v12 ? static_cast<long long>(indexing.maxDescriptorSetUpdateAfterBindSampledImages) : 0},
        {"maxPerStageDescriptorUpdateAfterBindSampledImages",
         v12 ? static_cast<long long>(indexing.maxPerStageDescriptorUpdateAfterBindSampledImages) : 0},
    };

    auto queueFamilies =
        load<PFN_vkGetPhysicalDeviceQueueFamilyProperties>(gipa, instance, "vkGetPhysicalDeviceQueueFamilyProperties");
    uint32_t familyCount = 0;
    queueFamilies(gpu, &familyCount, nullptr);
    std::vector<VkQueueFamilyProperties> families(familyCount);
    queueFamilies(gpu, &familyCount, families.data());
    auto graphics = std::find_if(families.begin(), families.end(), [](const VkQueueFamilyProperties &family) {
        return family.queueFlags & VK_QUEUE_GRAPHICS_BIT;
    });
    if (graphics == families.end())
        throw Failure{"the driver offers no graphics queue"};

    DriverFacts facts;
    facts.json = json(properties.properties, driver, extensions, featureList, limitList);
    facts.astc = core.textureCompressionASTC_LDR;
    facts.graphicsFamily = static_cast<uint32_t>(graphics - families.begin());
    return facts;
}
