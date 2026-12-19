// Loads one Vulkan driver, the phone's own or a custom one through libadrenotools, makes an
// instance and a device on it, and answers with what the driver says about itself as JSON:
// {"error": "..."} when a step fails. Each check runs in a fresh process, which exits after.

#include <dlfcn.h>
#include <jni.h>

#include <algorithm>
#include <cstdio>
#include <exception>
#include <string>
#include <utility>
#include <vector>

#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>

#ifdef MUNINN_ADRENOTOOLS
#include <adrenotools/driver.h>
#endif

namespace {

struct Failure {
    std::string reason;
};

std::string called(const char *call, VkResult result) {
    return std::string(call) + " returned " + std::to_string(static_cast<int>(result));
}

std::string dlText() {
    const char *error = dlerror();
    return error != nullptr ? error : "no reason given";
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

template <typename T> T load(PFN_vkGetInstanceProcAddr gipa, VkInstance instance, const char *name) {
    auto function = reinterpret_cast<T>(gipa(instance, name));
    if (function == nullptr)
        throw Failure{std::string("the driver has no ") + name};
    return function;
}

struct Instance {
    VkInstance handle = VK_NULL_HANDLE;
    PFN_vkDestroyInstance destroy = nullptr;
    ~Instance() {
        if (destroy != nullptr)
            destroy(handle, nullptr);
    }
};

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

std::string check(const char *nativeLibDir, const char *tmpDir, const char *driverDir, const char *libraryName) {
    void *lib = openVulkan(nativeLibDir, tmpDir, driverDir, libraryName);
    auto gipa = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
    if (gipa == nullptr)
        throw Failure{"the driver has no vkGetInstanceProcAddr"};

    uint32_t available = VK_API_VERSION_1_0;
    auto enumerateVersion =
        reinterpret_cast<PFN_vkEnumerateInstanceVersion>(gipa(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    if (enumerateVersion != nullptr)
        enumerateVersion(&available);
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "Muninn Bench";
    app.apiVersion = std::min(available, static_cast<uint32_t>(VK_API_VERSION_1_3));
    VkInstanceCreateInfo instanceInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    instanceInfo.pApplicationInfo = &app;
    auto createInstance = load<PFN_vkCreateInstance>(gipa, VK_NULL_HANDLE, "vkCreateInstance");
    Instance instance;
    VkResult result = createInstance(&instanceInfo, nullptr, &instance.handle);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateInstance", result)};
    instance.destroy = load<PFN_vkDestroyInstance>(gipa, instance.handle, "vkDestroyInstance");

    auto enumerateDevices = load<PFN_vkEnumeratePhysicalDevices>(gipa, instance.handle, "vkEnumeratePhysicalDevices");
    uint32_t count = 0;
    result = enumerateDevices(instance.handle, &count, nullptr);
    if (result != VK_SUCCESS)
        throw Failure{called("vkEnumeratePhysicalDevices", result)};
    if (count == 0)
        throw Failure{"the driver found no GPU"};
    std::vector<VkPhysicalDevice> gpus(count);
    enumerateDevices(instance.handle, &count, gpus.data());
    VkPhysicalDevice gpu = gpus[0];

    auto enumerateExtensions =
        load<PFN_vkEnumerateDeviceExtensionProperties>(gipa, instance.handle, "vkEnumerateDeviceExtensionProperties");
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

    auto getProperties =
        load<PFN_vkGetPhysicalDeviceProperties>(gipa, instance.handle, "vkGetPhysicalDeviceProperties");
    VkPhysicalDeviceProperties basic{};
    getProperties(gpu, &basic);
    uint32_t version = std::min(basic.apiVersion, app.apiVersion);

    VkPhysicalDeviceDriverProperties driver{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
    VkPhysicalDeviceSubgroupProperties subgroup{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_PROPERTIES};
    VkPhysicalDevicePushDescriptorPropertiesKHR push{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PUSH_DESCRIPTOR_PROPERTIES_KHR};
    VkPhysicalDeviceGraphicsPipelineLibraryPropertiesEXT library{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_GRAPHICS_PIPELINE_LIBRARY_PROPERTIES_EXT};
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
        if (has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME))
            *next = &library;
        load<PFN_vkGetPhysicalDeviceProperties2>(gipa, instance.handle, "vkGetPhysicalDeviceProperties2")(gpu,
                                                                                                          &properties);
        if (v12) {
            features.pNext = &features12;
            if (v13)
                features12.pNext = &features13;
        }
        load<PFN_vkGetPhysicalDeviceFeatures2>(gipa, instance.handle, "vkGetPhysicalDeviceFeatures2")(gpu, &features);
    } else {
        properties.properties = basic;
        load<PFN_vkGetPhysicalDeviceFeatures>(gipa, instance.handle, "vkGetPhysicalDeviceFeatures")(gpu,
                                                                                                    &features.features);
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
    };
    std::vector<std::pair<const char *, long long>> limitList = {
        {"maxPushDescriptors", has(VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME) ? push.maxPushDescriptors : 0},
        {"subgroupSize", subgroup.subgroupSize},
        {"maxBoundDescriptorSets", properties.properties.limits.maxBoundDescriptorSets},
        {"graphicsPipelineLibraryFastLinking",
         has(VK_EXT_GRAPHICS_PIPELINE_LIBRARY_EXTENSION_NAME) && library.graphicsPipelineLibraryFastLinking ? 1 : 0},
    };

    // A driver that lists itself can still fail to make a device; make one to be sure.
    auto queueFamilies = load<PFN_vkGetPhysicalDeviceQueueFamilyProperties>(gipa, instance.handle,
                                                                            "vkGetPhysicalDeviceQueueFamilyProperties");
    uint32_t familyCount = 0;
    queueFamilies(gpu, &familyCount, nullptr);
    std::vector<VkQueueFamilyProperties> families(familyCount);
    queueFamilies(gpu, &familyCount, families.data());
    auto graphics = std::find_if(families.begin(), families.end(), [](const VkQueueFamilyProperties &family) {
        return family.queueFlags & VK_QUEUE_GRAPHICS_BIT;
    });
    if (graphics == families.end())
        throw Failure{"the driver offers no graphics queue"};
    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = static_cast<uint32_t>(graphics - families.begin());
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    VkDeviceCreateInfo deviceInfo{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    deviceInfo.queueCreateInfoCount = 1;
    deviceInfo.pQueueCreateInfos = &queueInfo;
    VkDevice device = VK_NULL_HANDLE;
    result = load<PFN_vkCreateDevice>(gipa, instance.handle, "vkCreateDevice")(gpu, &deviceInfo, nullptr, &device);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateDevice", result)};
    auto getDeviceProc = load<PFN_vkGetDeviceProcAddr>(gipa, instance.handle, "vkGetDeviceProcAddr");
    auto destroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(getDeviceProc(device, "vkDestroyDevice"));
    if (destroyDevice != nullptr)
        destroyDevice(device, nullptr);

    return json(properties.properties, driver, extensions, featureList, limitList);
}

std::string text(JNIEnv *env, jstring value) {
    if (value == nullptr)
        return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars != nullptr ? chars : "";
    if (chars != nullptr)
        env->ReleaseStringUTFChars(value, chars);
    return out;
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL Java_io_github_theprismsystem_muninn_bench_NativeLoadCheck_run(
    JNIEnv *env, jobject, jstring nativeLibDir, jstring tmpDir, jstring driverDir, jstring libraryName) {
    std::string libs = text(env, nativeLibDir);
    std::string tmp = text(env, tmpDir);
    std::string dir = text(env, driverDir);
    std::string library = text(env, libraryName);
    std::string answer;
    try {
        answer = check(libs.c_str(), tmp.c_str(), driverDir != nullptr ? dir.c_str() : nullptr, library.c_str());
    } catch (const Failure &failure) {
        answer = "{\"error\":" + quoted(failure.reason) + "}";
    } catch (const std::exception &error) {
        answer = "{\"error\":" + quoted(error.what()) + "}";
    }
    return env->NewStringUTF(answer.c_str());
}
