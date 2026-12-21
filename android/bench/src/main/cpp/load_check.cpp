// Loads one Vulkan driver, the phone's own or a custom one through libadrenotools, makes an
// instance and a device on it, and answers with what the driver says about itself as JSON:
// {"error": "..."} when a step fails. Each check runs in a fresh process, which exits after.

#include <jni.h>

#include <exception>
#include <string>

#include "driver.h"

namespace {

struct Instance {
    VkInstance handle = VK_NULL_HANDLE;
    PFN_vkDestroyInstance destroy = nullptr;
    ~Instance() {
        if (destroy != nullptr)
            destroy(handle, nullptr);
    }
};

std::string check(const char *nativeLibDir, const char *tmpDir, const char *driverDir, const char *libraryName) {
    void *lib = openVulkan(nativeLibDir, tmpDir, driverDir, libraryName);
    PFN_vkGetInstanceProcAddr gipa = instanceProcAddr(lib);

    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "Muninn Bench";
    app.apiVersion = instanceVersion(gipa);
    VkInstanceCreateInfo instanceInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    instanceInfo.pApplicationInfo = &app;
    auto createInstance = reinterpret_cast<PFN_vkCreateInstance>(gipa(VK_NULL_HANDLE, "vkCreateInstance"));
    if (createInstance == nullptr)
        throw Failure{"the driver has no vkCreateInstance"};
    Instance instance;
    VkResult result = createInstance(&instanceInfo, nullptr, &instance.handle);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateInstance", result)};
    instance.destroy = reinterpret_cast<PFN_vkDestroyInstance>(gipa(instance.handle, "vkDestroyInstance"));

    VkPhysicalDevice gpu = firstGpu(gipa, instance.handle);
    DriverFacts facts = describeDriver(gipa, instance.handle, gpu, app.apiVersion);

    // A driver that lists itself can still fail to make a device; make one to be sure.
    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = facts.graphicsFamily;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    VkDeviceCreateInfo deviceInfo{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    deviceInfo.queueCreateInfoCount = 1;
    deviceInfo.pQueueCreateInfos = &queueInfo;
    auto createDevice = reinterpret_cast<PFN_vkCreateDevice>(gipa(instance.handle, "vkCreateDevice"));
    auto getDeviceProc = reinterpret_cast<PFN_vkGetDeviceProcAddr>(gipa(instance.handle, "vkGetDeviceProcAddr"));
    if (createDevice == nullptr || getDeviceProc == nullptr)
        throw Failure{"the driver has no vkCreateDevice"};
    VkDevice device = VK_NULL_HANDLE;
    result = createDevice(gpu, &deviceInfo, nullptr, &device);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateDevice", result)};
    auto destroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(getDeviceProc(device, "vkDestroyDevice"));
    if (destroyDevice != nullptr)
        destroyDevice(device, nullptr);
    return facts.json;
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
