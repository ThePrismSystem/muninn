#include "renderer.h"

#include <android/log.h>
#include <sys/system_properties.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <functional>

#include "driver.h"
#include "math.h"

namespace {

const uint32_t kGbufferVert[] =
#include "gbuffer.vert.inc"
    ;
const uint32_t kGbufferFrag[] =
#include "gbuffer.frag.inc"
    ;
const uint32_t kFullscreenVert[] =
#include "fullscreen.vert.inc"
    ;
const uint32_t kCompositeFrag[] =
#include "composite.frag.inc"
    ;

constexpr const char *kTag = "MuninnBench";
constexpr const char *kValidationLayer = "VK_LAYER_KHRONOS_validation";
constexpr uint64_t kWaitNs = 10'000'000'000ULL;
constexpr VkDeviceSize kVertexBytes = 32;
constexpr uint32_t kFrameUniformBytes = 256;
constexpr uint32_t kModelBytes = 64;
constexpr float kFovY = 1.0472f; // 60 degrees
constexpr float kNear = 10.0f;
constexpr float kFar = 6000.0f;
constexpr VkFormat kAlbedoFormat = VK_FORMAT_R8G8B8A8_UNORM;
constexpr VkFormat kNormalFormat = VK_FORMAT_A2B10G10R10_UNORM_PACK32;
constexpr VkFormat kDepthFormat = VK_FORMAT_D32_SFLOAT;
constexpr VkFormat kTextureFormat = VK_FORMAT_ASTC_8x8_SRGB_BLOCK;

/** The work's fields, in NativeScene.kt's order. */
struct Work {
    int width, height, presentMode, swapchainImages, framesInFlight, geometryPasses, pipelines, shaderSteps,
        uniformBytes, submits;
};
constexpr size_t kWorkInts = 10;

struct DrawInfo {
    uint32_t firstIndex, indexCount;
    int32_t vertexOffset;
    uint32_t mesh;
};

struct LevelInfo {
    uint32_t width, height, offset, size;
};

struct TextureInfo {
    uint32_t width, height;
    std::vector<LevelInfo> levels;
};

struct Buffer {
    VkBuffer buffer = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    uint8_t *mapped = nullptr;
};

struct Image {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
};

struct Slot {
    VkCommandPool pool = VK_NULL_HANDLE;
    std::vector<VkCommandBuffer> commands;
    VkFence fence = VK_NULL_HANDLE;
    VkSemaphore acquired = VK_NULL_HANDLE;
    VkDescriptorSet sceneSet = VK_NULL_HANDLE;
    Buffer frameUniforms;
    bool used = false;
};

/** One render pass of a frame. A pass that draws to the swapchain needs the image first. */
struct Pass {
    bool presents;
    std::function<void(VkCommandBuffer)> record;
};

void check(VkResult result, const char *call) {
    if (result != VK_SUCCESS)
        throw Failure{called(call, result)};
}

bool validationWanted() {
    char value[PROP_VALUE_MAX] = {};
    __system_property_get("debug.muninn.validation", value);
    return std::strcmp(value, "1") == 0;
}

VKAPI_ATTR VkBool32 VKAPI_CALL logValidation(VkDebugUtilsMessageSeverityFlagBitsEXT severity,
                                             VkDebugUtilsMessageTypeFlagsEXT,
                                             const VkDebugUtilsMessengerCallbackDataEXT *data, void *) {
    int priority = severity >= VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT     ? ANDROID_LOG_ERROR
                   : severity >= VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT ? ANDROID_LOG_WARN
                                                                                 : ANDROID_LOG_INFO;
    __android_log_print(priority, kTag, "%s", data->pMessage);
    return VK_FALSE;
}

} // namespace

struct Renderer::State {
    Vk vk;
    VkInstance instance = VK_NULL_HANDLE;
    VkDebugUtilsMessengerEXT messenger = VK_NULL_HANDLE;
    VkSurfaceKHR surface = VK_NULL_HANDLE;
    VkPhysicalDevice gpu = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    VkQueue queue = VK_NULL_HANDLE;
    uint32_t family = 0;
    VkPhysicalDeviceProperties properties{};
    VkPhysicalDeviceMemoryProperties memory{};
    std::string json;

    Work work{};
    std::vector<int> meshTextures;
    std::vector<std::array<float, 16>> transforms;
    std::vector<DrawInfo> draws;
    std::vector<TextureInfo> textureInfos;
    float light[3] = {0.0f, -1.0f, 0.0f};

    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    VkFormat swapFormat = VK_FORMAT_UNDEFINED;
    VkExtent2D swapExtent{};
    bool encodeGamma = false;
    std::vector<VkImageView> swapViews;
    std::vector<VkFramebuffer> swapFramebuffers;
    std::vector<VkSemaphore> rendered;

    Buffer vertices, indices, drawUniforms;
    VkDeviceSize drawStride = 0;
    std::vector<std::vector<uint8_t>> drawBlocks;
    std::vector<Image> textures;
    VkSampler repeatSampler = VK_NULL_HANDLE, clampSampler = VK_NULL_HANDLE;
    Image albedo, normals, depth;

    // G-buffer passes by (clears, last): the first clears, the last leaves the targets readable.
    VkRenderPass gbufferPasses[2][2] = {};
    VkFramebuffer gbufferFramebuffer = VK_NULL_HANDLE;
    VkRenderPass compositePass = VK_NULL_HANDLE;

    VkDescriptorSetLayout sceneLayout = VK_NULL_HANDLE, materialLayout = VK_NULL_HANDLE,
                          compositeSetLayout = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool = VK_NULL_HANDLE;
    std::vector<VkDescriptorSet> materialSets;
    VkDescriptorSet compositeSet = VK_NULL_HANDLE;
    VkPipelineLayout gbufferLayout = VK_NULL_HANDLE, compositeLayout = VK_NULL_HANDLE;
    VkShaderModule gbufferVert = VK_NULL_HANDLE, gbufferFrag = VK_NULL_HANDLE, fullscreenVert = VK_NULL_HANDLE,
                   compositeFrag = VK_NULL_HANDLE;
    std::vector<VkPipeline> materialPipelines;
    int built = 0;
    VkPipeline compositePipeline = VK_NULL_HANDLE;

    VkQueryPool queries = VK_NULL_HANDLE;
    bool timing = false;
    uint64_t timestampMask = 0;
    std::vector<Slot> slots;
    uint64_t frameIndex = 0;

    // Run in reverse when the renderer goes, so each object goes before what it was made from.
    std::vector<std::function<void()>> cleanup;

    ~State() {
        if (device != VK_NULL_HANDLE)
            vk.vkDeviceWaitIdle(device);
        for (auto it = cleanup.rbegin(); it != cleanup.rend(); ++it)
            (*it)();
    }

    void readScene(const SceneInput &scene);
    void createInstance(const DriverPaths &paths);
    void createDevice(ANativeWindow *window);
    void createSwapchain(ANativeWindow *window);
    uint32_t memoryType(uint32_t bits, VkMemoryPropertyFlags wanted) const;
    Buffer createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, bool hostVisible);
    Image createImage(uint32_t width, uint32_t height, uint32_t levels, VkFormat format, VkImageUsageFlags usage,
                      VkImageAspectFlags aspect);
    void uploadScene(const SceneInput &scene);
    void createTargets();
    VkRenderPass createGbufferPass(bool clears, bool last);
    void createPasses();
    VkShaderModule shader(const uint32_t *code, size_t bytes);
    void createDescriptors();
    void createPipelines();
    VkPipeline createMaterialPipeline(int index);
    void createSlots();
    std::vector<Pass> framePasses(int pipelinesInUse, uint32_t &image);
    void recordGbuffer(VkCommandBuffer commands, int pass, int pipelinesInUse);
    void recordComposite(VkCommandBuffer commands, uint32_t image);
};

void Renderer::State::readScene(const SceneInput &scene) {
    const std::vector<int32_t> &ints = scene.ints;
    if (ints.size() < kWorkInts + 3)
        throw Failure{"the scene came without its work"};
    work = Work{ints[0], ints[1], ints[2], ints[3], ints[4], ints[5], ints[6], ints[7], ints[8], ints[9]};
    size_t at = kWorkInts;
    int meshCount = ints[at++];
    int drawCount = ints[at++];
    int textureCount = ints[at++];
    for (int i = 0; i < meshCount; ++i)
        meshTextures.push_back(ints.at(at++));
    for (int i = 0; i < drawCount; ++i) {
        DrawInfo draw{static_cast<uint32_t>(ints.at(at)), static_cast<uint32_t>(ints.at(at + 1)), ints.at(at + 2),
                      static_cast<uint32_t>(ints.at(at + 3))};
        draws.push_back(draw);
        at += 4;
    }
    for (int i = 0; i < textureCount; ++i) {
        TextureInfo texture{static_cast<uint32_t>(ints.at(at)), static_cast<uint32_t>(ints.at(at + 1)), {}};
        int levels = ints.at(at + 2);
        at += 3;
        for (int level = 0; level < levels; ++level) {
            texture.levels.push_back({static_cast<uint32_t>(ints.at(at)), static_cast<uint32_t>(ints.at(at + 1)),
                                      static_cast<uint32_t>(ints.at(at + 2)), static_cast<uint32_t>(ints.at(at + 3))});
            at += 4;
        }
        textureInfos.push_back(texture);
    }
    if (scene.floats.size() < 9 + 16 * static_cast<size_t>(meshCount) ||
        scene.buffers.size() < 2 + static_cast<size_t>(textureCount))
        throw Failure{"the scene came incomplete"};
    std::copy(scene.floats.begin(), scene.floats.begin() + 3, light);
    for (int i = 0; i < meshCount; ++i) {
        std::array<float, 16> transform{};
        std::copy_n(scene.floats.begin() + 9 + 16 * i, 16, transform.begin());
        transforms.push_back(transform);
    }
}

void Renderer::State::createInstance(const DriverPaths &paths) {
    void *library = openVulkan(paths.nativeLibDir.c_str(), paths.tmpDir.c_str(),
                               paths.driverDir.empty() ? nullptr : paths.driverDir.c_str(), paths.libraryName.c_str());
    vk.vkGetInstanceProcAddr = instanceProcAddr(library);
    auto gipa = vk.vkGetInstanceProcAddr;

    // Only the phone's own driver goes through Android's loader, so only it can have the layer.
    bool validate = false;
    if (validationWanted()) {
        auto enumerateLayers = reinterpret_cast<PFN_vkEnumerateInstanceLayerProperties>(
            gipa(VK_NULL_HANDLE, "vkEnumerateInstanceLayerProperties"));
        uint32_t count = 0;
        if (enumerateLayers != nullptr && enumerateLayers(&count, nullptr) == VK_SUCCESS) {
            std::vector<VkLayerProperties> layers(count);
            enumerateLayers(&count, layers.data());
            validate = std::any_of(layers.begin(), layers.end(), [](const VkLayerProperties &layer) {
                return std::strcmp(layer.layerName, kValidationLayer) == 0;
            });
        }
    }

    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "Muninn Bench";
    app.apiVersion = instanceVersion(gipa);
    std::vector<const char *> extensions = {VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME};
    if (validate)
        extensions.push_back(VK_EXT_DEBUG_UTILS_EXTENSION_NAME);
    VkInstanceCreateInfo info{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &app;
    info.enabledExtensionCount = static_cast<uint32_t>(extensions.size());
    info.ppEnabledExtensionNames = extensions.data();
    if (validate) {
        info.enabledLayerCount = 1;
        info.ppEnabledLayerNames = &kValidationLayer;
    }
    auto createInstance = reinterpret_cast<PFN_vkCreateInstance>(gipa(VK_NULL_HANDLE, "vkCreateInstance"));
    if (createInstance == nullptr)
        throw Failure{"the driver has no vkCreateInstance"};
    check(createInstance(&info, nullptr, &instance), "vkCreateInstance");
    vk.vkDestroyInstance = reinterpret_cast<PFN_vkDestroyInstance>(gipa(instance, "vkDestroyInstance"));
    cleanup.push_back([this] { vk.vkDestroyInstance(instance, nullptr); });
    vk.loadInstance(instance);

    if (validate && vk.vkCreateDebugUtilsMessengerEXT != nullptr) {
        VkDebugUtilsMessengerCreateInfoEXT messengerInfo{VK_STRUCTURE_TYPE_DEBUG_UTILS_MESSENGER_CREATE_INFO_EXT};
        messengerInfo.messageSeverity =
            VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT;
        messengerInfo.messageType = VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT |
                                    VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT |
                                    VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT;
        messengerInfo.pfnUserCallback = logValidation;
        check(vk.vkCreateDebugUtilsMessengerEXT(instance, &messengerInfo, nullptr, &messenger),
              "vkCreateDebugUtilsMessengerEXT");
        cleanup.push_back([this] { vk.vkDestroyDebugUtilsMessengerEXT(instance, messenger, nullptr); });
        __android_log_print(ANDROID_LOG_INFO, kTag, "validation is on");
    }

    gpu = firstGpu(gipa, instance);
    DriverFacts facts = describeDriver(gipa, instance, gpu, app.apiVersion);
    json = facts.json;
    family = facts.graphicsFamily;
    if (!facts.astc)
        throw Failure{"the driver has no ASTC textures"};
    vk.vkGetPhysicalDeviceProperties(gpu, &properties);
    vk.vkGetPhysicalDeviceMemoryProperties(gpu, &memory);
}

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
    vk.vkGetPhysicalDeviceFormatProperties(gpu, kDepthFormat, &format);
    if (!(format.optimalTilingFeatures & VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT))
        throw Failure{"the driver has no 32-bit depth buffer"};

    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = family;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    VkPhysicalDeviceFeatures features{};
    features.textureCompressionASTC_LDR = VK_TRUE;
    const char *swapchainExtension = VK_KHR_SWAPCHAIN_EXTENSION_NAME;
    VkDeviceCreateInfo info{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    info.queueCreateInfoCount = 1;
    info.pQueueCreateInfos = &queueInfo;
    info.enabledExtensionCount = 1;
    info.ppEnabledExtensionNames = &swapchainExtension;
    info.pEnabledFeatures = &features;
    check(vk.vkCreateDevice(gpu, &info, nullptr, &device), "vkCreateDevice");
    vk.vkDestroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(vk.vkGetDeviceProcAddr(device, "vkDestroyDevice"));
    if (vk.vkDestroyDevice == nullptr)
        throw Failure{"the driver has no vkDestroyDevice"};
    cleanup.push_back([this] { vk.vkDestroyDevice(device, nullptr); });
    vk.loadDevice(device);
    vk.vkGetDeviceQueue(device, family, 0, &queue);

    if (static_cast<uint32_t>(work.uniformBytes) > properties.limits.maxUniformBufferRange)
        throw Failure{"the driver's uniform buffers hold at most " +
                      std::to_string(properties.limits.maxUniformBufferRange) + " bytes"};
}

void Renderer::State::createSwapchain(ANativeWindow *window) {
    VkSurfaceCapabilitiesKHR caps{};
    check(vk.vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu, surface, &caps),
          "vkGetPhysicalDeviceSurfaceCapabilitiesKHR");
    VkExtent2D extent = caps.currentExtent;
    if (extent.width == UINT32_MAX) {
        extent.width = static_cast<uint32_t>(ANativeWindow_getWidth(window));
        extent.height = static_cast<uint32_t>(ANativeWindow_getHeight(window));
    } else if (caps.currentTransform &
               (VK_SURFACE_TRANSFORM_ROTATE_90_BIT_KHR | VK_SURFACE_TRANSFORM_ROTATE_270_BIT_KHR)) {
        // Android reports the extent turned to the display; without pre-rotation the
        // compositor turns the window's own size.
        std::swap(extent.width, extent.height);
    }
    swapExtent = extent;

    uint32_t count = 0;
    vk.vkGetPhysicalDeviceSurfaceFormatsKHR(gpu, surface, &count, nullptr);
    std::vector<VkSurfaceFormatKHR> formats(count);
    vk.vkGetPhysicalDeviceSurfaceFormatsKHR(gpu, surface, &count, formats.data());
    if (formats.empty())
        throw Failure{"the window offers no formats"};
    VkSurfaceFormatKHR chosen = formats[0];
    for (const auto &format : formats)
        if (format.format == VK_FORMAT_R8G8B8A8_SRGB || format.format == VK_FORMAT_B8G8R8A8_SRGB) {
            chosen = format;
            break;
        }
    swapFormat = chosen.format;
    encodeGamma = swapFormat != VK_FORMAT_R8G8B8A8_SRGB && swapFormat != VK_FORMAT_B8G8R8A8_SRGB;

    vk.vkGetPhysicalDeviceSurfacePresentModesKHR(gpu, surface, &count, nullptr);
    std::vector<VkPresentModeKHR> modes(count);
    vk.vkGetPhysicalDeviceSurfacePresentModesKHR(gpu, surface, &count, modes.data());
    VkPresentModeKHR mode = VK_PRESENT_MODE_FIFO_KHR;
    if (work.presentMode == 1 && std::find(modes.begin(), modes.end(), VK_PRESENT_MODE_MAILBOX_KHR) != modes.end())
        mode = VK_PRESENT_MODE_MAILBOX_KHR;

    uint32_t images = std::max(static_cast<uint32_t>(work.swapchainImages), caps.minImageCount);
    if (caps.maxImageCount > 0)
        images = std::min(images, caps.maxImageCount);
    VkCompositeAlphaFlagBitsKHR alpha = VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    for (auto candidate : {VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR, VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR,
                           VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR, VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR})
        if (caps.supportedCompositeAlpha & candidate) {
            alpha = candidate;
            break;
        }

    VkSwapchainCreateInfoKHR info{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
    info.surface = surface;
    info.minImageCount = images;
    info.imageFormat = chosen.format;
    info.imageColorSpace = chosen.colorSpace;
    info.imageExtent = swapExtent;
    info.imageArrayLayers = 1;
    info.imageUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
    info.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    info.preTransform = (caps.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
                            ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR
                            : caps.currentTransform;
    info.compositeAlpha = alpha;
    info.presentMode = mode;
    info.clipped = VK_TRUE;
    check(vk.vkCreateSwapchainKHR(device, &info, nullptr, &swapchain), "vkCreateSwapchainKHR");
    cleanup.push_back([this] { vk.vkDestroySwapchainKHR(device, swapchain, nullptr); });

    vk.vkGetSwapchainImagesKHR(device, swapchain, &count, nullptr);
    std::vector<VkImage> swapImages(count);
    vk.vkGetSwapchainImagesKHR(device, swapchain, &count, swapImages.data());
    for (VkImage image : swapImages) {
        VkImageViewCreateInfo viewInfo{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
        viewInfo.image = image;
        viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
        viewInfo.format = swapFormat;
        viewInfo.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        VkImageView view = VK_NULL_HANDLE;
        check(vk.vkCreateImageView(device, &viewInfo, nullptr, &view), "vkCreateImageView");
        cleanup.push_back([this, view] { vk.vkDestroyImageView(device, view, nullptr); });
        swapViews.push_back(view);
        VkSemaphoreCreateInfo semaphoreInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        VkSemaphore semaphore = VK_NULL_HANDLE;
        check(vk.vkCreateSemaphore(device, &semaphoreInfo, nullptr, &semaphore), "vkCreateSemaphore");
        cleanup.push_back([this, semaphore] { vk.vkDestroySemaphore(device, semaphore, nullptr); });
        rendered.push_back(semaphore);
    }
}

uint32_t Renderer::State::memoryType(uint32_t bits, VkMemoryPropertyFlags wanted) const {
    for (uint32_t i = 0; i < memory.memoryTypeCount; ++i)
        if ((bits & (1u << i)) && (memory.memoryTypes[i].propertyFlags & wanted) == wanted)
            return i;
    // Device-local is a preference; any type the resource allows will do.
    if (!(wanted & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT))
        for (uint32_t i = 0; i < memory.memoryTypeCount; ++i)
            if (bits & (1u << i))
                return i;
    throw Failure{"the driver offers no memory the scene can use"};
}

Buffer Renderer::State::createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, bool hostVisible) {
    Buffer out;
    VkBufferCreateInfo info{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
    info.size = std::max<VkDeviceSize>(size, 4);
    info.usage = usage;
    info.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
    check(vk.vkCreateBuffer(device, &info, nullptr, &out.buffer), "vkCreateBuffer");
    VkBuffer buffer = out.buffer;
    cleanup.push_back([this, buffer] { vk.vkDestroyBuffer(device, buffer, nullptr); });
    VkMemoryRequirements needs{};
    vk.vkGetBufferMemoryRequirements(device, out.buffer, &needs);
    VkMemoryAllocateInfo allocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    allocation.allocationSize = needs.size;
    allocation.memoryTypeIndex = memoryType(needs.memoryTypeBits, hostVisible ? VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT |
                                                                                    VK_MEMORY_PROPERTY_HOST_COHERENT_BIT
                                                                              : VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    check(vk.vkAllocateMemory(device, &allocation, nullptr, &out.memory), "vkAllocateMemory");
    VkDeviceMemory memoryHandle = out.memory;
    cleanup.push_back([this, memoryHandle] { vk.vkFreeMemory(device, memoryHandle, nullptr); });
    check(vk.vkBindBufferMemory(device, out.buffer, out.memory, 0), "vkBindBufferMemory");
    if (hostVisible) {
        void *mapped = nullptr;
        check(vk.vkMapMemory(device, out.memory, 0, VK_WHOLE_SIZE, 0, &mapped), "vkMapMemory");
        out.mapped = static_cast<uint8_t *>(mapped);
    }
    return out;
}

Image Renderer::State::createImage(uint32_t width, uint32_t height, uint32_t levels, VkFormat format,
                                   VkImageUsageFlags usage, VkImageAspectFlags aspect) {
    Image out;
    VkImageCreateInfo info{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    info.imageType = VK_IMAGE_TYPE_2D;
    info.format = format;
    info.extent = {width, height, 1};
    info.mipLevels = levels;
    info.arrayLayers = 1;
    info.samples = VK_SAMPLE_COUNT_1_BIT;
    info.tiling = VK_IMAGE_TILING_OPTIMAL;
    info.usage = usage;
    info.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
    info.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    check(vk.vkCreateImage(device, &info, nullptr, &out.image), "vkCreateImage");
    VkImage image = out.image;
    cleanup.push_back([this, image] { vk.vkDestroyImage(device, image, nullptr); });
    VkMemoryRequirements needs{};
    vk.vkGetImageMemoryRequirements(device, out.image, &needs);
    VkMemoryAllocateInfo allocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    allocation.allocationSize = needs.size;
    allocation.memoryTypeIndex = memoryType(needs.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    check(vk.vkAllocateMemory(device, &allocation, nullptr, &out.memory), "vkAllocateMemory");
    VkDeviceMemory memoryHandle = out.memory;
    cleanup.push_back([this, memoryHandle] { vk.vkFreeMemory(device, memoryHandle, nullptr); });
    check(vk.vkBindImageMemory(device, out.image, out.memory, 0), "vkBindImageMemory");
    VkImageViewCreateInfo viewInfo{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    viewInfo.image = out.image;
    viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
    viewInfo.format = format;
    viewInfo.subresourceRange = {aspect, 0, levels, 0, 1};
    check(vk.vkCreateImageView(device, &viewInfo, nullptr, &out.view), "vkCreateImageView");
    VkImageView view = out.view;
    cleanup.push_back([this, view] { vk.vkDestroyImageView(device, view, nullptr); });
    return out;
}

void Renderer::State::uploadScene(const SceneInput &scene) {
    VkDeviceSize vertexBytes = scene.bufferBytes[0];
    VkDeviceSize indexBytes = scene.bufferBytes[1];
    std::vector<VkDeviceSize> textureAt;
    VkDeviceSize total = vertexBytes + indexBytes;
    for (size_t i = 0; i < textureInfos.size(); ++i) {
        total = (total + 15) / 16 * 16; // ASTC copies start on a 16-byte block
        textureAt.push_back(total);
        total += scene.bufferBytes[2 + i];
    }
    Buffer staging = createBuffer(total, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, true);
    std::memcpy(staging.mapped, scene.buffers[0], vertexBytes);
    std::memcpy(staging.mapped + vertexBytes, scene.buffers[1], indexBytes);
    for (size_t i = 0; i < textureInfos.size(); ++i)
        std::memcpy(staging.mapped + textureAt[i], scene.buffers[2 + i], scene.bufferBytes[2 + i]);

    vertices = createBuffer(vertexBytes, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT, false);
    indices = createBuffer(indexBytes, VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT, false);
    for (const TextureInfo &info : textureInfos)
        textures.push_back(createImage(info.width, info.height, static_cast<uint32_t>(info.levels.size()),
                                       kTextureFormat, VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT,
                                       VK_IMAGE_ASPECT_COLOR_BIT));

    VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    poolInfo.queueFamilyIndex = family;
    VkCommandPool pool = VK_NULL_HANDLE;
    check(vk.vkCreateCommandPool(device, &poolInfo, nullptr, &pool), "vkCreateCommandPool");
    cleanup.push_back([this, pool] { vk.vkDestroyCommandPool(device, pool, nullptr); });
    VkCommandBufferAllocateInfo allocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    allocation.commandPool = pool;
    allocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    allocation.commandBufferCount = 1;
    VkCommandBuffer commands = VK_NULL_HANDLE;
    check(vk.vkAllocateCommandBuffers(device, &allocation, &commands), "vkAllocateCommandBuffers");
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    vk.vkBeginCommandBuffer(commands, &begin);
    VkBufferCopy vertexCopy{0, 0, vertexBytes};
    vk.vkCmdCopyBuffer(commands, staging.buffer, vertices.buffer, 1, &vertexCopy);
    VkBufferCopy indexCopy{vertexBytes, 0, indexBytes};
    vk.vkCmdCopyBuffer(commands, staging.buffer, indices.buffer, 1, &indexCopy);
    for (size_t i = 0; i < textureInfos.size(); ++i) {
        const TextureInfo &info = textureInfos[i];
        auto levels = static_cast<uint32_t>(info.levels.size());
        VkImageMemoryBarrier barrier{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = textures[i].image;
        barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, levels, 0, 1};
        barrier.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        barrier.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        barrier.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0,
                                nullptr, 0, nullptr, 1, &barrier);
        std::vector<VkBufferImageCopy> copies;
        for (uint32_t level = 0; level < levels; ++level) {
            VkBufferImageCopy copy{};
            copy.bufferOffset = textureAt[i] + info.levels[level].offset;
            copy.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, level, 0, 1};
            copy.imageExtent = {info.levels[level].width, info.levels[level].height, 1};
            copies.push_back(copy);
        }
        vk.vkCmdCopyBufferToImage(commands, staging.buffer, textures[i].image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                                  static_cast<uint32_t>(copies.size()), copies.data());
        barrier.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        barrier.newLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        barrier.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
        vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, 0, 0,
                                nullptr, 0, nullptr, 1, &barrier);
    }
    VkMemoryBarrier geometry{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    geometry.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    geometry.dstAccessMask = VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK_ACCESS_INDEX_READ_BIT;
    vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT, 0, 1,
                            &geometry, 0, nullptr, 0, nullptr);
    vk.vkEndCommandBuffer(commands);

    VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    VkFence fence = VK_NULL_HANDLE;
    check(vk.vkCreateFence(device, &fenceInfo, nullptr, &fence), "vkCreateFence");
    cleanup.push_back([this, fence] { vk.vkDestroyFence(device, fence, nullptr); });
    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    submit.commandBufferCount = 1;
    submit.pCommandBuffers = &commands;
    check(vk.vkQueueSubmit(queue, 1, &submit, fence), "vkQueueSubmit");
    check(vk.vkWaitForFences(device, 1, &fence, VK_TRUE, kWaitNs * 6), "vkWaitForFences");
}

void Renderer::State::createTargets() {
    auto width = static_cast<uint32_t>(work.width);
    auto height = static_cast<uint32_t>(work.height);
    VkImageUsageFlags color = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
    albedo = createImage(width, height, 1, kAlbedoFormat, color, VK_IMAGE_ASPECT_COLOR_BIT);
    normals = createImage(width, height, 1, kNormalFormat, color, VK_IMAGE_ASPECT_COLOR_BIT);
    depth = createImage(width, height, 1, kDepthFormat,
                        VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT,
                        VK_IMAGE_ASPECT_DEPTH_BIT);

    VkSamplerCreateInfo samplerInfo{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
    samplerInfo.magFilter = samplerInfo.minFilter = VK_FILTER_LINEAR;
    samplerInfo.mipmapMode = VK_SAMPLER_MIPMAP_MODE_LINEAR;
    samplerInfo.addressModeU = samplerInfo.addressModeV = samplerInfo.addressModeW = VK_SAMPLER_ADDRESS_MODE_REPEAT;
    samplerInfo.maxLod = VK_LOD_CLAMP_NONE;
    check(vk.vkCreateSampler(device, &samplerInfo, nullptr, &repeatSampler), "vkCreateSampler");
    cleanup.push_back([this] { vk.vkDestroySampler(device, repeatSampler, nullptr); });
    samplerInfo.addressModeU = samplerInfo.addressModeV = samplerInfo.addressModeW =
        VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    samplerInfo.maxLod = 0.0f;
    check(vk.vkCreateSampler(device, &samplerInfo, nullptr, &clampSampler), "vkCreateSampler");
    cleanup.push_back([this] { vk.vkDestroySampler(device, clampSampler, nullptr); });
}

VkRenderPass Renderer::State::createGbufferPass(bool clears, bool last) {
    auto attachment = [&](VkFormat format, VkImageLayout drawing, VkImageLayout reading) {
        VkAttachmentDescription out{};
        out.format = format;
        out.samples = VK_SAMPLE_COUNT_1_BIT;
        out.loadOp = clears ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;
        out.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
        out.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        out.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
        out.initialLayout = clears ? VK_IMAGE_LAYOUT_UNDEFINED : drawing;
        out.finalLayout = last ? reading : drawing;
        return out;
    };
    VkAttachmentDescription attachments[] = {
        attachment(kAlbedoFormat, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL),
        attachment(kNormalFormat, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL),
        attachment(kDepthFormat, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL,
                   VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL),
    };
    VkAttachmentReference colors[] = {{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL},
                                      {1, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL}};
    VkAttachmentReference depthReference{2, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL};
    VkSubpassDescription subpass{};
    subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
    subpass.colorAttachmentCount = 2;
    subpass.pColorAttachments = colors;
    subpass.pDepthStencilAttachment = &depthReference;

    constexpr VkPipelineStageFlags attachmentStages = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                                                      VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT |
                                                      VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
    constexpr VkAccessFlags attachmentWrites =
        VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
    VkSubpassDependency dependencies[2] = {};
    // After the last frame read the targets and the previous pass wrote them.
    dependencies[0].srcSubpass = VK_SUBPASS_EXTERNAL;
    dependencies[0].dstSubpass = 0;
    dependencies[0].srcStageMask = attachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    dependencies[0].srcAccessMask = attachmentWrites;
    dependencies[0].dstStageMask = attachmentStages;
    dependencies[0].dstAccessMask =
        attachmentWrites | VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT;
    // Before the passes that read the targets. Every variant carries both dependencies, so all
    // four stay compatible with the one framebuffer and the material pipelines.
    dependencies[1].srcSubpass = 0;
    dependencies[1].dstSubpass = VK_SUBPASS_EXTERNAL;
    dependencies[1].srcStageMask = attachmentStages;
    dependencies[1].srcAccessMask = attachmentWrites;
    dependencies[1].dstStageMask = VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    dependencies[1].dstAccessMask = VK_ACCESS_SHADER_READ_BIT;

    VkRenderPassCreateInfo info{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
    info.attachmentCount = 3;
    info.pAttachments = attachments;
    info.subpassCount = 1;
    info.pSubpasses = &subpass;
    info.dependencyCount = 2;
    info.pDependencies = dependencies;
    VkRenderPass pass = VK_NULL_HANDLE;
    check(vk.vkCreateRenderPass(device, &info, nullptr, &pass), "vkCreateRenderPass");
    cleanup.push_back([this, pass] { vk.vkDestroyRenderPass(device, pass, nullptr); });
    return pass;
}

void Renderer::State::createPasses() {
    for (int clears = 0; clears < 2; ++clears)
        for (int last = 0; last < 2; ++last)
            gbufferPasses[clears][last] = createGbufferPass(clears == 1, last == 1);
    VkImageView views[] = {albedo.view, normals.view, depth.view};
    VkFramebufferCreateInfo framebufferInfo{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
    framebufferInfo.renderPass = gbufferPasses[1][1];
    framebufferInfo.attachmentCount = 3;
    framebufferInfo.pAttachments = views;
    framebufferInfo.width = static_cast<uint32_t>(work.width);
    framebufferInfo.height = static_cast<uint32_t>(work.height);
    framebufferInfo.layers = 1;
    check(vk.vkCreateFramebuffer(device, &framebufferInfo, nullptr, &gbufferFramebuffer), "vkCreateFramebuffer");
    cleanup.push_back([this] { vk.vkDestroyFramebuffer(device, gbufferFramebuffer, nullptr); });

    VkAttachmentDescription color{};
    color.format = swapFormat;
    color.samples = VK_SAMPLE_COUNT_1_BIT;
    color.loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    color.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    color.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    color.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    color.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    color.finalLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    VkAttachmentReference reference{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription subpass{};
    subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
    subpass.colorAttachmentCount = 1;
    subpass.pColorAttachments = &reference;
    VkSubpassDependency dependency{};
    dependency.srcSubpass = VK_SUBPASS_EXTERNAL;
    dependency.srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    dependency.dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    dependency.dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    VkRenderPassCreateInfo info{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
    info.attachmentCount = 1;
    info.pAttachments = &color;
    info.subpassCount = 1;
    info.pSubpasses = &subpass;
    info.dependencyCount = 1;
    info.pDependencies = &dependency;
    check(vk.vkCreateRenderPass(device, &info, nullptr, &compositePass), "vkCreateRenderPass");
    cleanup.push_back([this] { vk.vkDestroyRenderPass(device, compositePass, nullptr); });

    for (VkImageView view : swapViews) {
        VkFramebufferCreateInfo swapInfo{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
        swapInfo.renderPass = compositePass;
        swapInfo.attachmentCount = 1;
        swapInfo.pAttachments = &view;
        swapInfo.width = swapExtent.width;
        swapInfo.height = swapExtent.height;
        swapInfo.layers = 1;
        VkFramebuffer framebuffer = VK_NULL_HANDLE;
        check(vk.vkCreateFramebuffer(device, &swapInfo, nullptr, &framebuffer), "vkCreateFramebuffer");
        cleanup.push_back([this, framebuffer] { vk.vkDestroyFramebuffer(device, framebuffer, nullptr); });
        swapFramebuffers.push_back(framebuffer);
    }
}

VkShaderModule Renderer::State::shader(const uint32_t *code, size_t bytes) {
    VkShaderModuleCreateInfo info{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
    info.codeSize = bytes;
    info.pCode = code;
    VkShaderModule module = VK_NULL_HANDLE;
    check(vk.vkCreateShaderModule(device, &info, nullptr, &module), "vkCreateShaderModule");
    cleanup.push_back([this, module] { vk.vkDestroyShaderModule(device, module, nullptr); });
    return module;
}

void Renderer::State::createDescriptors() {
    auto layout = [&](std::vector<VkDescriptorSetLayoutBinding> bindings) {
        VkDescriptorSetLayoutCreateInfo info{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        info.bindingCount = static_cast<uint32_t>(bindings.size());
        info.pBindings = bindings.data();
        VkDescriptorSetLayout out = VK_NULL_HANDLE;
        check(vk.vkCreateDescriptorSetLayout(device, &info, nullptr, &out), "vkCreateDescriptorSetLayout");
        cleanup.push_back([this, out] { vk.vkDestroyDescriptorSetLayout(device, out, nullptr); });
        return out;
    };
    sceneLayout = layout({{0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, 1, VK_SHADER_STAGE_VERTEX_BIT, nullptr},
                          {1, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 1, VK_SHADER_STAGE_VERTEX_BIT, nullptr}});
    materialLayout = layout({{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr}});
    compositeSetLayout =
        layout({{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr},
                {1, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr}});

    auto slotCount = static_cast<uint32_t>(work.framesInFlight);
    auto textureCount = static_cast<uint32_t>(textures.size());
    VkDescriptorPoolSize sizes[] = {
        {VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, slotCount},
        {VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, slotCount},
        {VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, textureCount + 16},
    };
    VkDescriptorPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    poolInfo.maxSets = slotCount + textureCount + 16;
    poolInfo.poolSizeCount = 3;
    poolInfo.pPoolSizes = sizes;
    check(vk.vkCreateDescriptorPool(device, &poolInfo, nullptr, &descriptorPool), "vkCreateDescriptorPool");
    cleanup.push_back([this] { vk.vkDestroyDescriptorPool(device, descriptorPool, nullptr); });

    auto allocate = [&](VkDescriptorSetLayout setLayout) {
        VkDescriptorSetAllocateInfo info{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        info.descriptorPool = descriptorPool;
        info.descriptorSetCount = 1;
        info.pSetLayouts = &setLayout;
        VkDescriptorSet out = VK_NULL_HANDLE;
        check(vk.vkAllocateDescriptorSets(device, &info, &out), "vkAllocateDescriptorSets");
        return out;
    };
    auto writeImage = [&](VkDescriptorSet set, uint32_t binding, VkImageView view, VkSampler sampler) {
        VkDescriptorImageInfo image{sampler, view, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
        VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
        write.dstSet = set;
        write.dstBinding = binding;
        write.descriptorCount = 1;
        write.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
        write.pImageInfo = &image;
        vk.vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
    };
    for (const Image &texture : textures) {
        VkDescriptorSet set = allocate(materialLayout);
        writeImage(set, 0, texture.view, repeatSampler);
        materialSets.push_back(set);
    }
    compositeSet = allocate(compositeSetLayout);
    writeImage(compositeSet, 0, albedo.view, clampSampler);
    writeImage(compositeSet, 1, normals.view, clampSampler);

    // Each draw's block of uniform data, laid out per frame slot.
    VkDeviceSize alignment = std::max<VkDeviceSize>(properties.limits.minUniformBufferOffsetAlignment, 16);
    drawStride = (static_cast<VkDeviceSize>(work.uniformBytes) + alignment - 1) / alignment * alignment;
    VkDeviceSize slotBytes = drawStride * std::max<size_t>(draws.size(), 1);
    drawUniforms = createBuffer(slotBytes * slotCount, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true);
    for (const auto &transform : transforms) {
        std::vector<uint8_t> block(static_cast<size_t>(work.uniformBytes), 0);
        std::memcpy(block.data(), transform.data(), kModelBytes);
        drawBlocks.push_back(block);
    }

    for (uint32_t i = 0; i < slotCount; ++i) {
        Slot slot;
        slot.frameUniforms = createBuffer(kFrameUniformBytes, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true);
        slot.sceneSet = allocate(sceneLayout);
        VkDescriptorBufferInfo drawInfo{drawUniforms.buffer, slotBytes * i,
                                        static_cast<VkDeviceSize>(work.uniformBytes)};
        VkDescriptorBufferInfo frameInfo{slot.frameUniforms.buffer, 0, kFrameUniformBytes};
        VkWriteDescriptorSet writes[2] = {{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET},
                                          {VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET}};
        writes[0].dstSet = slot.sceneSet;
        writes[0].dstBinding = 0;
        writes[0].descriptorCount = 1;
        writes[0].descriptorType = VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
        writes[0].pBufferInfo = &drawInfo;
        writes[1].dstSet = slot.sceneSet;
        writes[1].dstBinding = 1;
        writes[1].descriptorCount = 1;
        writes[1].descriptorType = VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
        writes[1].pBufferInfo = &frameInfo;
        vk.vkUpdateDescriptorSets(device, 2, writes, 0, nullptr);
        slots.push_back(slot);
    }
}

void Renderer::State::createPipelines() {
    gbufferVert = shader(kGbufferVert, sizeof kGbufferVert);
    gbufferFrag = shader(kGbufferFrag, sizeof kGbufferFrag);
    fullscreenVert = shader(kFullscreenVert, sizeof kFullscreenVert);
    compositeFrag = shader(kCompositeFrag, sizeof kCompositeFrag);

    VkDescriptorSetLayout gbufferSets[] = {sceneLayout, materialLayout};
    VkPipelineLayoutCreateInfo layoutInfo{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    layoutInfo.setLayoutCount = 2;
    layoutInfo.pSetLayouts = gbufferSets;
    check(vk.vkCreatePipelineLayout(device, &layoutInfo, nullptr, &gbufferLayout), "vkCreatePipelineLayout");
    cleanup.push_back([this] { vk.vkDestroyPipelineLayout(device, gbufferLayout, nullptr); });

    VkPushConstantRange push{VK_SHADER_STAGE_FRAGMENT_BIT, 0, 16};
    layoutInfo.setLayoutCount = 1;
    layoutInfo.pSetLayouts = &compositeSetLayout;
    layoutInfo.pushConstantRangeCount = 1;
    layoutInfo.pPushConstantRanges = &push;
    check(vk.vkCreatePipelineLayout(device, &layoutInfo, nullptr, &compositeLayout), "vkCreatePipelineLayout");
    cleanup.push_back([this] { vk.vkDestroyPipelineLayout(device, compositeLayout, nullptr); });

    materialPipelines.assign(static_cast<size_t>(work.pipelines), VK_NULL_HANDLE);
    cleanup.push_back([this] {
        for (VkPipeline pipeline : materialPipelines)
            if (pipeline != VK_NULL_HANDLE)
                vk.vkDestroyPipeline(device, pipeline, nullptr);
    });

    VkPipelineShaderStageCreateInfo stages[2] = {{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO},
                                                 {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO}};
    stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
    stages[0].module = fullscreenVert;
    stages[0].pName = "main";
    stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
    stages[1].module = compositeFrag;
    stages[1].pName = "main";
    VkPipelineVertexInputStateCreateInfo input{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    VkPipelineInputAssemblyStateCreateInfo assembly{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
    assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
    viewport.viewportCount = 1;
    viewport.scissorCount = 1;
    VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
    raster.polygonMode = VK_POLYGON_MODE_FILL;
    raster.cullMode = VK_CULL_MODE_NONE;
    raster.lineWidth = 1.0f;
    VkPipelineMultisampleStateCreateInfo multisample{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
    multisample.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
    VkPipelineColorBlendAttachmentState blendAttachment{};
    blendAttachment.colorWriteMask =
        VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
    VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
    blend.attachmentCount = 1;
    blend.pAttachments = &blendAttachment;
    VkDynamicState dynamicStates[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
    VkPipelineDynamicStateCreateInfo dynamic{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
    dynamic.dynamicStateCount = 2;
    dynamic.pDynamicStates = dynamicStates;
    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.stageCount = 2;
    info.pStages = stages;
    info.pVertexInputState = &input;
    info.pInputAssemblyState = &assembly;
    info.pViewportState = &viewport;
    info.pRasterizationState = &raster;
    info.pMultisampleState = &multisample;
    info.pColorBlendState = &blend;
    info.pDynamicState = &dynamic;
    info.layout = compositeLayout;
    info.renderPass = compositePass;
    check(vk.vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &info, nullptr, &compositePipeline),
          "vkCreateGraphicsPipelines");
    cleanup.push_back([this] { vk.vkDestroyPipeline(device, compositePipeline, nullptr); });
}

VkPipeline Renderer::State::createMaterialPipeline(int index) {
    VkSpecializationMapEntry entries[2] = {{0, 0, sizeof(int32_t)}, {1, sizeof(int32_t), sizeof(int32_t)}};
    int32_t constants[2] = {index, work.shaderSteps};
    VkSpecializationInfo specialization{2, entries, sizeof constants, constants};
    VkPipelineShaderStageCreateInfo stages[2] = {{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO},
                                                 {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO}};
    stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
    stages[0].module = gbufferVert;
    stages[0].pName = "main";
    stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
    stages[1].module = gbufferFrag;
    stages[1].pName = "main";
    stages[1].pSpecializationInfo = &specialization;

    VkVertexInputBindingDescription binding{0, static_cast<uint32_t>(kVertexBytes), VK_VERTEX_INPUT_RATE_VERTEX};
    VkVertexInputAttributeDescription attributes[] = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32B32_SFLOAT, 12},
        {2, 0, VK_FORMAT_R32G32_SFLOAT, 24},
    };
    VkPipelineVertexInputStateCreateInfo input{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    input.vertexBindingDescriptionCount = 1;
    input.pVertexBindingDescriptions = &binding;
    input.vertexAttributeDescriptionCount = 3;
    input.pVertexAttributeDescriptions = attributes;
    VkPipelineInputAssemblyStateCreateInfo assembly{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
    assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
    viewport.viewportCount = 1;
    viewport.scissorCount = 1;
    VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
    raster.polygonMode = VK_POLYGON_MODE_FILL;
    raster.cullMode = VK_CULL_MODE_NONE;
    raster.lineWidth = 1.0f;
    VkPipelineMultisampleStateCreateInfo multisample{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
    multisample.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
    VkPipelineDepthStencilStateCreateInfo depthState{VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO};
    depthState.depthTestEnable = VK_TRUE;
    depthState.depthWriteEnable = VK_TRUE;
    depthState.depthCompareOp = VK_COMPARE_OP_LESS;
    VkPipelineColorBlendAttachmentState blendAttachments[2] = {};
    for (auto &attachment : blendAttachments)
        attachment.colorWriteMask =
            VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
    VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
    blend.attachmentCount = 2;
    blend.pAttachments = blendAttachments;
    VkDynamicState dynamicStates[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
    VkPipelineDynamicStateCreateInfo dynamic{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
    dynamic.dynamicStateCount = 2;
    dynamic.pDynamicStates = dynamicStates;
    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.stageCount = 2;
    info.pStages = stages;
    info.pVertexInputState = &input;
    info.pInputAssemblyState = &assembly;
    info.pViewportState = &viewport;
    info.pRasterizationState = &raster;
    info.pMultisampleState = &multisample;
    info.pDepthStencilState = &depthState;
    info.pColorBlendState = &blend;
    info.pDynamicState = &dynamic;
    info.layout = gbufferLayout;
    info.renderPass = gbufferPasses[1][0];
    VkPipeline pipeline = VK_NULL_HANDLE;
    // No pipeline cache: each pipeline compiles as a player's first sight of a shader does.
    check(vk.vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &info, nullptr, &pipeline),
          "vkCreateGraphicsPipelines");
    built += 1;
    return pipeline;
}

void Renderer::State::createSlots() {
    uint32_t familyCount = 0;
    std::vector<VkQueueFamilyProperties> families;
    // Timestamps need both the queue's valid bits and the device's word that graphics has them.
    {
        PFN_vkGetPhysicalDeviceQueueFamilyProperties queueFamilies = vk.vkGetPhysicalDeviceQueueFamilyProperties;
        queueFamilies(gpu, &familyCount, nullptr);
        families.resize(familyCount);
        queueFamilies(gpu, &familyCount, families.data());
    }
    uint32_t validBits = families[family].timestampValidBits;
    timing = validBits > 0 && properties.limits.timestampComputeAndGraphics;
    timestampMask = validBits >= 64 ? ~0ULL : (1ULL << validBits) - 1;
    auto slotCount = static_cast<uint32_t>(slots.size());
    if (timing) {
        VkQueryPoolCreateInfo queryInfo{VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO};
        queryInfo.queryType = VK_QUERY_TYPE_TIMESTAMP;
        queryInfo.queryCount = 2 * slotCount;
        check(vk.vkCreateQueryPool(device, &queryInfo, nullptr, &queries), "vkCreateQueryPool");
        cleanup.push_back([this] { vk.vkDestroyQueryPool(device, queries, nullptr); });
    }
    auto commandCount = static_cast<uint32_t>(std::min(work.submits, work.geometryPasses + 1));
    for (Slot &slot : slots) {
        VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        poolInfo.queueFamilyIndex = family;
        check(vk.vkCreateCommandPool(device, &poolInfo, nullptr, &slot.pool), "vkCreateCommandPool");
        VkCommandPool pool = slot.pool;
        cleanup.push_back([this, pool] { vk.vkDestroyCommandPool(device, pool, nullptr); });
        VkCommandBufferAllocateInfo allocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        allocation.commandPool = slot.pool;
        allocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocation.commandBufferCount = commandCount;
        slot.commands.resize(commandCount);
        check(vk.vkAllocateCommandBuffers(device, &allocation, slot.commands.data()), "vkAllocateCommandBuffers");
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        fenceInfo.flags = VK_FENCE_CREATE_SIGNALED_BIT;
        check(vk.vkCreateFence(device, &fenceInfo, nullptr, &slot.fence), "vkCreateFence");
        VkFence fence = slot.fence;
        cleanup.push_back([this, fence] { vk.vkDestroyFence(device, fence, nullptr); });
        VkSemaphoreCreateInfo semaphoreInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        check(vk.vkCreateSemaphore(device, &semaphoreInfo, nullptr, &slot.acquired), "vkCreateSemaphore");
        VkSemaphore semaphore = slot.acquired;
        cleanup.push_back([this, semaphore] { vk.vkDestroySemaphore(device, semaphore, nullptr); });
    }
}

std::vector<Pass> Renderer::State::framePasses(int pipelinesInUse, uint32_t &image) {
    std::vector<Pass> passes;
    for (int pass = 0; pass < work.geometryPasses; ++pass)
        passes.push_back({false, [this, pass, pipelinesInUse](VkCommandBuffer commands) {
                              recordGbuffer(commands, pass, pipelinesInUse);
                          }});
    passes.push_back({true, [this, &image](VkCommandBuffer commands) { recordComposite(commands, image); }});
    return passes;
}

void Renderer::State::recordGbuffer(VkCommandBuffer commands, int pass, int pipelinesInUse) {
    size_t drawCount = draws.size();
    auto passes = static_cast<size_t>(work.geometryPasses);
    size_t first = drawCount * static_cast<size_t>(pass) / passes;
    size_t end = drawCount * static_cast<size_t>(pass + 1) / passes;
    bool clears = pass == 0;
    bool last = pass == work.geometryPasses - 1;
    VkClearValue clears3[3] = {};
    clears3[1].color = {{0.5f, 0.5f, 0.5f, 1.0f}};
    clears3[2].depthStencil = {1.0f, 0};
    VkRenderPassBeginInfo begin{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
    begin.renderPass = gbufferPasses[clears ? 1 : 0][last ? 1 : 0];
    begin.framebuffer = gbufferFramebuffer;
    begin.renderArea.extent = {static_cast<uint32_t>(work.width), static_cast<uint32_t>(work.height)};
    begin.clearValueCount = clears ? 3 : 0;
    begin.pClearValues = clears ? clears3 : nullptr;
    vk.vkCmdBeginRenderPass(commands, &begin, VK_SUBPASS_CONTENTS_INLINE);
    VkViewport view{0.0f, 0.0f, static_cast<float>(work.width), static_cast<float>(work.height), 0.0f, 1.0f};
    vk.vkCmdSetViewport(commands, 0, 1, &view);
    vk.vkCmdSetScissor(commands, 0, 1, &begin.renderArea);
    VkDeviceSize zero = 0;
    vk.vkCmdBindVertexBuffers(commands, 0, 1, &vertices.buffer, &zero);
    vk.vkCmdBindIndexBuffer(commands, indices.buffer, 0, VK_INDEX_TYPE_UINT32);

    Slot &slot = slots[frameIndex % slots.size()];
    VkPipeline bound = VK_NULL_HANDLE;
    int boundTexture = -1;
    for (size_t d = first; d < end; ++d) {
        auto index = static_cast<size_t>(static_cast<int>(d) % pipelinesInUse);
        if (materialPipelines[index] == VK_NULL_HANDLE)
            materialPipelines[index] = createMaterialPipeline(static_cast<int>(index));
        if (materialPipelines[index] != bound) {
            bound = materialPipelines[index];
            vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, bound);
        }
        const DrawInfo &draw = draws[d];
        int texture = meshTextures[draw.mesh];
        if (texture != boundTexture) {
            boundTexture = texture;
            vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, gbufferLayout, 1, 1,
                                       &materialSets[static_cast<size_t>(texture)], 0, nullptr);
        }
        auto offset = static_cast<uint32_t>(drawStride * d);
        vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, gbufferLayout, 0, 1, &slot.sceneSet, 1,
                                   &offset);
        vk.vkCmdDrawIndexed(commands, draw.indexCount, 1, draw.firstIndex, draw.vertexOffset, 0);
    }
    vk.vkCmdEndRenderPass(commands);
}

void Renderer::State::recordComposite(VkCommandBuffer commands, uint32_t image) {
    VkRenderPassBeginInfo begin{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
    begin.renderPass = compositePass;
    begin.framebuffer = swapFramebuffers[image];
    begin.renderArea.extent = swapExtent;
    vk.vkCmdBeginRenderPass(commands, &begin, VK_SUBPASS_CONTENTS_INLINE);
    VkViewport view{0.0f, 0.0f, static_cast<float>(swapExtent.width), static_cast<float>(swapExtent.height),
                    0.0f, 1.0f};
    vk.vkCmdSetViewport(commands, 0, 1, &view);
    vk.vkCmdSetScissor(commands, 0, 1, &begin.renderArea);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, compositePipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, compositeLayout, 0, 1, &compositeSet, 0,
                               nullptr);
    float constants[4] = {light[0], light[1], light[2], encodeGamma ? 1.0f : 0.0f};
    vk.vkCmdPushConstants(commands, compositeLayout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof constants, constants);
    vk.vkCmdDraw(commands, 3, 1, 0, 0);
    vk.vkCmdEndRenderPass(commands);
}

Renderer::Renderer(ANativeWindow *window, const DriverPaths &paths, const SceneInput &scene)
    : state(std::make_unique<State>()) {
    State &s = *state;
    s.readScene(scene);
    s.createInstance(paths);
    s.createDevice(window);
    s.createSwapchain(window);
    s.uploadScene(scene);
    s.createTargets();
    s.createPasses();
    s.createDescriptors();
    s.createPipelines();
    s.createSlots();
}

Renderer::~Renderer() = default;

const std::string &Renderer::propertiesJson() const { return state->json; }

int Renderer::pipelinesBuilt() const { return state->built; }

int64_t Renderer::frame(const float *pose, int pipelinesInUse, float seconds) {
    State &s = *state;
    auto slotIndex = static_cast<uint32_t>(s.frameIndex % s.slots.size());
    Slot &slot = s.slots[slotIndex];
    VkResult waited = s.vk.vkWaitForFences(s.device, 1, &slot.fence, VK_TRUE, kWaitNs);
    if (waited == VK_TIMEOUT)
        throw Failure{"the GPU didn't finish a frame within 10 seconds"};
    check(waited, "vkWaitForFences");

    int64_t gpuNs = kNoTiming;
    if (slot.used && s.timing) {
        uint64_t stamps[2] = {};
        if (s.vk.vkGetQueryPoolResults(s.device, s.queries, 2 * slotIndex, 2, sizeof stamps, stamps, sizeof(uint64_t),
                                       VK_QUERY_RESULT_64_BIT) == VK_SUCCESS) {
            uint64_t ticks = (stamps[1] - stamps[0]) & s.timestampMask;
            gpuNs = static_cast<int64_t>(static_cast<double>(ticks) * s.properties.limits.timestampPeriod);
        }
    }
    check(s.vk.vkResetFences(s.device, 1, &slot.fence), "vkResetFences");
    check(s.vk.vkResetCommandPool(s.device, slot.pool, 0), "vkResetCommandPool");

    Vec3 eye{pose[0], pose[1], pose[2]};
    Vec3 target{pose[3], pose[4], pose[5]};
    Mat4 viewProjection =
        perspective(kFovY, static_cast<float>(s.work.width) / static_cast<float>(s.work.height), kNear, kFar) *
        lookAt(eye, target, {0.0f, 1.0f, 0.0f});
    float frameData[28] = {};
    std::memcpy(frameData, viewProjection.m, sizeof viewProjection.m);
    std::copy(s.light, s.light + 3, frameData + 16);
    frameData[20] = eye.x;
    frameData[21] = eye.y;
    frameData[22] = eye.z;
    frameData[24] = seconds;
    std::memcpy(slot.frameUniforms.mapped, frameData, sizeof frameData);
    VkDeviceSize slotBytes = s.drawStride * s.draws.size();
    uint8_t *blocks = s.drawUniforms.mapped + slotBytes * slotIndex;
    for (size_t d = 0; d < s.draws.size(); ++d)
        std::memcpy(blocks + s.drawStride * d, s.drawBlocks[s.draws[d].mesh].data(), s.drawBlocks[0].size());

    uint32_t image = 0;
    std::vector<Pass> passes = s.framePasses(std::max(pipelinesInUse, 1), image);
    size_t segments = slot.commands.size();
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    size_t next = 0;
    for (size_t segment = 0; segment < segments; ++segment) {
        size_t end = passes.size() * (segment + 1) / segments;
        VkCommandBuffer commands = slot.commands[segment];
        bool presents = false;
        for (size_t p = next; p < end; ++p)
            presents = presents || passes[p].presents;
        if (presents) {
            VkResult acquired =
                s.vk.vkAcquireNextImageKHR(s.device, s.swapchain, kWaitNs, slot.acquired, VK_NULL_HANDLE, &image);
            if (acquired == VK_TIMEOUT)
                throw Failure{"the window didn't free an image within 10 seconds"};
            if (acquired != VK_SUBOPTIMAL_KHR)
                check(acquired, "vkAcquireNextImageKHR");
        }
        s.vk.vkBeginCommandBuffer(commands, &begin);
        if (segment == 0 && s.timing) {
            s.vk.vkCmdResetQueryPool(commands, s.queries, 2 * slotIndex, 2);
            s.vk.vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, s.queries, 2 * slotIndex);
        }
        for (; next < end; ++next)
            passes[next].record(commands);
        bool lastSegment = segment + 1 == segments;
        if (lastSegment && s.timing)
            s.vk.vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, s.queries, 2 * slotIndex + 1);
        check(s.vk.vkEndCommandBuffer(commands), "vkEndCommandBuffer");

        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &commands;
        VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        if (presents) {
            submit.waitSemaphoreCount = 1;
            submit.pWaitSemaphores = &slot.acquired;
            submit.pWaitDstStageMask = &waitStage;
        }
        if (lastSegment) {
            submit.signalSemaphoreCount = 1;
            submit.pSignalSemaphores = &s.rendered[image];
        }
        check(s.vk.vkQueueSubmit(s.queue, 1, &submit, lastSegment ? slot.fence : VK_NULL_HANDLE), "vkQueueSubmit");
    }

    VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    present.waitSemaphoreCount = 1;
    present.pWaitSemaphores = &s.rendered[image];
    present.swapchainCount = 1;
    present.pSwapchains = &s.swapchain;
    present.pImageIndices = &image;
    VkResult presented = s.vk.vkQueuePresentKHR(s.queue, &present);
    if (presented != VK_SUBOPTIMAL_KHR)
        check(presented, "vkQueuePresentKHR");
    slot.used = true;
    s.frameIndex += 1;
    return gpuNs;
}
