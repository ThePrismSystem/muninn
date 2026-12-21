#include "renderer.h"

#include <android/log.h>
#include <sys/system_properties.h>

#include <algorithm>
#include <cmath>
#include <cstring>

#include "frame_plan.h"
#include "gpu_time.h"
#include "renderer_state.h"
#include "shaders.h"

using namespace render;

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

constexpr const char *kTag = "MuninnBench";
constexpr const char *kValidationLayer = "VK_LAYER_KHRONOS_validation";
constexpr uint64_t kWaitNs = 10'000'000'000ULL;
constexpr uint32_t kModelBytes = 64;
constexpr float kFovY = 1.0472f; // 60 degrees
constexpr float kNear = 10.0f;
constexpr float kFar = 6000.0f;
constexpr float kSunStrength = 3.0f;
// Sizes as fractions of the scene's diagonal, so they hold whatever units the scene uses.
constexpr float kParticleSize = 0.002f;
constexpr float kShadowOffset = 0.0005f;

bool validationWanted() {
    char value[PROP_VALUE_MAX] = {};
    __system_property_get("debug.muninn.validation", value);
    return std::strcmp(value, "1") == 0;
}

VKAPI_ATTR VkBool32 VKAPI_CALL logValidation(VkDebugUtilsMessageSeverityFlagBitsEXT severity,
                                             VkDebugUtilsMessageTypeFlagsEXT,
                                             const VkDebugUtilsMessengerCallbackDataEXT *data, void *) {
    // The timeline probe sets an event on the host while a submitted command buffer waits for it, as
    // the player's own probe does; nothing else here uses events.
    for (const char *probe : {"VUID-vkCmdWaitEvents-srcStageMask-01158", "VUID-vkSetEvent-event-09543"})
        if (data->pMessageIdName != nullptr && std::strcmp(data->pMessageIdName, probe) == 0)
            return VK_FALSE;
    int priority = severity >= VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT     ? ANDROID_LOG_ERROR
                   : severity >= VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT ? ANDROID_LOG_WARN
                                                                                 : ANDROID_LOG_INFO;
    __android_log_print(priority, kTag, "%s", data->pMessage);
    return VK_FALSE;
}

void put(float *to, const Vec3 &v, float w) {
    to[0] = v.x;
    to[1] = v.y;
    to[2] = v.z;
    to[3] = w;
}

} // namespace

namespace render {

void check(VkResult result, const char *call) {
    if (result != VK_SUCCESS)
        throw Failure{called(call, result)};
}

VkAttachmentDescription attachment(VkFormat format, VkAttachmentLoadOp load, VkImageLayout initial,
                                   VkImageLayout final) {
    VkAttachmentDescription out{};
    out.format = format;
    out.samples = VK_SAMPLE_COUNT_1_BIT;
    out.loadOp = load;
    out.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    out.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    out.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    out.initialLayout = initial;
    out.finalLayout = final;
    return out;
}

} // namespace render

Renderer::State::~State() {
    // A recording job still building pipelines skips them from here, so it ends soon.
    if (bank)
        bank->stop();
    // The threads first: they finish what's queued, and nothing may use the queue during the wait. The
    // host's timeline thread stays until the GPU is idle, since a copy can wait for a value it signals.
    recordingWorker.reset();
    presentWorker.reset();
    if (device != VK_NULL_HANDLE)
        vk.vkDeviceWaitIdle(device);
    submission.reset();
    for (auto it = cleanup.rbegin(); it != cleanup.rend(); ++it)
        (*it)();
}

void Renderer::State::readScene(const SceneInput &scene) {
    const std::vector<int32_t> &ints = scene.ints;
    if (ints.size() < kWorkInts + 3)
        throw Failure{"the scene came without its work"};
    size_t at = 0;
    for (int *field : {&work.width,
                       &work.height,
                       &work.presentMode,
                       &work.swapchainImages,
                       &work.framesInFlight,
                       &work.geometryPasses,
                       &work.pipelines,
                       &work.shaderSteps,
                       &work.uniformBytes,
                       &work.submits,
                       &work.renderApi,
                       &work.generalLayouts,
                       &work.postPasses,
                       &work.barriers,
                       &work.descriptors,
                       &work.descriptorLock,
                       &work.bindlessSlots,
                       &work.dynamicState,
                       &work.dynamicStateFilter,
                       &work.vertexInput,
                       &work.vertexLayouts,
                       &work.resetDepthStencil,
                       &work.depthPrepass,
                       &work.depthOnlyBlend,
                       &work.pipelineLibraries,
                       &work.backgroundThreads,
                       &work.compileSlots,
                       &work.prewarmThreads,
                       &work.basePipelines,
                       &work.occlusionQueries,
                       &work.sync,
                       &work.recordingThread,
                       &work.presentCopy,
                       &work.presentWaitsWithHostTimeline,
                       &work.shaderShape,
                       &work.shaderKilobytesMin,
                       &work.shaderKilobytesMax})
        *field = ints[at++];
    int meshCount = ints[at++];
    int drawCount = ints[at++];
    int textureCount = ints[at++];
    for (int i = 0; i < meshCount; ++i)
        meshTextures.push_back(ints.at(at++));
    meshRanges.resize(static_cast<size_t>(meshCount));
    for (int i = 0; i < drawCount; ++i) {
        DrawInfo draw{static_cast<uint32_t>(ints.at(at)), static_cast<uint32_t>(ints.at(at + 1)), ints.at(at + 2),
                      static_cast<uint32_t>(ints.at(at + 3))};
        at += 4;
        // Each mesh's draws come in order, so its range runs from its first draw over all of them.
        MeshRange &range = meshRanges.at(draw.mesh);
        if (range.indexCount == 0) {
            range.firstIndex = draw.firstIndex;
            range.vertexOffset = draw.vertexOffset;
        }
        range.indexCount += draw.indexCount;
        draws.push_back(draw);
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
    const std::vector<float> &floats = scene.floats;
    if (floats.size() < 9 + 16 * static_cast<size_t>(meshCount) ||
        scene.buffers.size() < 2 + static_cast<size_t>(textureCount))
        throw Failure{"the scene came incomplete"};
    light = Vec3{floats[0], floats[1], floats[2]}.normalized();
    boundsMin = Vec3{floats[3], floats[4], floats[5]};
    boundsMax = Vec3{floats[6], floats[7], floats[8]};
    for (int i = 0; i < meshCount; ++i) {
        std::array<float, 16> transform{};
        std::copy_n(floats.begin() + 9 + 16 * i, 16, transform.begin());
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
    apiVersion = std::min(app.apiVersion, properties.apiVersion);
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
    if (work.presentCopy != 0) {
        // The present thread copies each frame in with a blit.
        if (!(caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT))
            throw Failure{"the window's images can't be copied into"};
        VkFormatProperties blit{};
        vk.vkGetPhysicalDeviceFormatProperties(gpu, swapFormat, &blit);
        constexpr VkFormatFeatureFlags blits = VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK_FORMAT_FEATURE_BLIT_DST_BIT;
        if ((blit.optimalTilingFeatures & blits) != blits)
            throw Failure{"the driver can't blit the window's format"};
        info.imageUsage |= VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    }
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
    swapImages.resize(count);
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
    out.width = width;
    out.height = height;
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

VkSampler Renderer::State::createSampler(const VkSamplerCreateInfo &info) {
    VkSampler sampler = VK_NULL_HANDLE;
    check(vk.vkCreateSampler(device, &info, nullptr, &sampler), "vkCreateSampler");
    cleanup.push_back([this, sampler] { vk.vkDestroySampler(device, sampler, nullptr); });
    return sampler;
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
        barrier.newLayout = readLayout(false);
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

    VkSamplerCreateInfo info{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
    info.magFilter = info.minFilter = VK_FILTER_LINEAR;
    info.mipmapMode = VK_SAMPLER_MIPMAP_MODE_LINEAR;
    info.addressModeU = info.addressModeV = info.addressModeW = VK_SAMPLER_ADDRESS_MODE_REPEAT;
    info.maxLod = VK_LOD_CLAMP_NONE;
    repeatSampler = createSampler(info);
    info.addressModeU = info.addressModeV = info.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    info.maxLod = 0.0f;
    clampSampler = createSampler(info);
    info.magFilter = info.minFilter = VK_FILTER_NEAREST;
    info.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
    nearestSampler = createSampler(info);
    // Nearest, so the format needn't filter depth; the shader takes its own four taps. Outside
    // the shadow map counts as lit.
    info.addressModeU = info.addressModeV = info.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER;
    info.borderColor = VK_BORDER_COLOR_FLOAT_OPAQUE_WHITE;
    info.compareEnable = VK_TRUE;
    info.compareOp = VK_COMPARE_OP_LESS_OR_EQUAL;
    shadowSampler = createSampler(info);

    createFrameTargets();
}

VkRenderPass Renderer::State::createRenderPass(const std::vector<VkAttachmentDescription> &attachments,
                                               VkImageLayout depthLayout,
                                               const std::array<VkSubpassDependency, 2> &dependencies) {
    bool hasDepth = depthLayout != VK_IMAGE_LAYOUT_UNDEFINED;
    std::vector<VkAttachmentReference> colors;
    for (uint32_t i = 0; i + (hasDepth ? 1 : 0) < attachments.size(); ++i)
        colors.push_back({i, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL});
    VkAttachmentReference depthReference{static_cast<uint32_t>(attachments.size()) - 1, depthLayout};
    VkSubpassDescription subpass{};
    subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
    subpass.colorAttachmentCount = static_cast<uint32_t>(colors.size());
    subpass.pColorAttachments = colors.data();
    subpass.pDepthStencilAttachment = hasDepth ? &depthReference : nullptr;
    VkRenderPassCreateInfo info{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
    info.attachmentCount = static_cast<uint32_t>(attachments.size());
    info.pAttachments = attachments.data();
    info.subpassCount = 1;
    info.pSubpasses = &subpass;
    info.dependencyCount = static_cast<uint32_t>(dependencies.size());
    info.pDependencies = dependencies.data();
    VkRenderPass pass = VK_NULL_HANDLE;
    check(vk.vkCreateRenderPass(device, &info, nullptr, &pass), "vkCreateRenderPass");
    cleanup.push_back([this, pass] { vk.vkDestroyRenderPass(device, pass, nullptr); });
    return pass;
}

VkFramebuffer Renderer::State::createFramebuffer(VkRenderPass pass, const std::vector<VkImageView> &views,
                                                 uint32_t width, uint32_t height) {
    VkFramebufferCreateInfo info{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
    info.renderPass = pass;
    info.attachmentCount = static_cast<uint32_t>(views.size());
    info.pAttachments = views.data();
    info.width = width;
    info.height = height;
    info.layers = 1;
    VkFramebuffer framebuffer = VK_NULL_HANDLE;
    check(vk.vkCreateFramebuffer(device, &info, nullptr, &framebuffer), "vkCreateFramebuffer");
    cleanup.push_back([this, framebuffer] { vk.vkDestroyFramebuffer(device, framebuffer, nullptr); });
    return framebuffer;
}

VkRenderPass Renderer::State::createGbufferPass(bool clears, bool last) {
    VkAttachmentLoadOp load = clears ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;
    auto drawn = [&](VkFormat format, VkImageLayout drawing, VkImageLayout reading) {
        return attachment(format, load, clears ? VK_IMAGE_LAYOUT_UNDEFINED : drawing, last ? reading : drawing);
    };
    std::vector<VkAttachmentDescription> attachments = {
        drawn(kAlbedoFormat, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL),
        drawn(kNormalFormat, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL),
        drawn(kDepthFormat, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL,
              VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL),
    };
    constexpr VkPipelineStageFlags attachmentStages = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                                                      VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT |
                                                      VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
    constexpr VkAccessFlags attachmentWrites =
        VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
    // Every variant carries the same two dependencies, so all four stay compatible with the one
    // framebuffer and the material pipelines.
    std::array<VkSubpassDependency, 2> dependencies{};
    // After the last frame read the targets and the previous pass wrote them.
    dependencies[0].srcSubpass = VK_SUBPASS_EXTERNAL;
    dependencies[0].dstSubpass = 0;
    dependencies[0].srcStageMask = attachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    dependencies[0].srcAccessMask = attachmentWrites;
    dependencies[0].dstStageMask = attachmentStages;
    dependencies[0].dstAccessMask =
        attachmentWrites | VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT;
    // Before lighting reads the targets and the particles test against the depth.
    dependencies[1].srcSubpass = 0;
    dependencies[1].dstSubpass = VK_SUBPASS_EXTERNAL;
    dependencies[1].srcStageMask = attachmentStages;
    dependencies[1].srcAccessMask = attachmentWrites;
    dependencies[1].dstStageMask = attachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    dependencies[1].dstAccessMask = VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT;
    return createRenderPass(attachments, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, dependencies);
}

void Renderer::State::createGbufferPasses() {
    for (int clears = 0; clears < 2; ++clears)
        for (int last = 0; last < 2; ++last)
            gbufferPasses[clears][last] = createGbufferPass(clears == 1, last == 1);
    gbufferFramebuffer = createFramebuffer(gbufferPasses[1][1], {albedo.view, normals.view, depth.view},
                                           static_cast<uint32_t>(work.width), static_cast<uint32_t>(work.height));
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

VkDescriptorSetLayout Renderer::State::setLayout(const std::vector<VkDescriptorSetLayoutBinding> &bindings) {
    VkDescriptorSetLayoutCreateInfo info{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    info.bindingCount = static_cast<uint32_t>(bindings.size());
    info.pBindings = bindings.data();
    VkDescriptorSetLayout out = VK_NULL_HANDLE;
    check(vk.vkCreateDescriptorSetLayout(device, &info, nullptr, &out), "vkCreateDescriptorSetLayout");
    cleanup.push_back([this, out] { vk.vkDestroyDescriptorSetLayout(device, out, nullptr); });
    return out;
}

VkDescriptorSet Renderer::State::allocateSet(VkDescriptorSetLayout layout) {
    VkDescriptorSetAllocateInfo info{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    info.descriptorPool = descriptorPool;
    info.descriptorSetCount = 1;
    info.pSetLayouts = &layout;
    VkDescriptorSet out = VK_NULL_HANDLE;
    check(vk.vkAllocateDescriptorSets(device, &info, &out), "vkAllocateDescriptorSets");
    return out;
}

void Renderer::State::writeImage(VkDescriptorSet set, uint32_t binding, VkImageView view, VkSampler sampler,
                                 VkImageLayout layout) {
    VkDescriptorImageInfo image{sampler, view, layout};
    VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
    write.dstSet = set;
    write.dstBinding = binding;
    write.descriptorCount = 1;
    write.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    write.pImageInfo = &image;
    vk.vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
}

void Renderer::State::writeBuffer(VkDescriptorSet set, uint32_t binding, VkDescriptorType type, VkBuffer buffer,
                                  VkDeviceSize offset, VkDeviceSize range) {
    VkDescriptorBufferInfo info{buffer, offset, range};
    VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
    write.dstSet = set;
    write.dstBinding = binding;
    write.descriptorCount = 1;
    write.descriptorType = type;
    write.pBufferInfo = &info;
    vk.vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
}

VkPipelineLayout Renderer::State::pipelineLayout(const std::vector<VkDescriptorSetLayout> &sets,
                                                 VkShaderStageFlags pushStages, uint32_t pushBytes) {
    VkPushConstantRange push{pushStages, 0, pushBytes};
    VkPipelineLayoutCreateInfo info{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    info.setLayoutCount = static_cast<uint32_t>(sets.size());
    info.pSetLayouts = sets.data();
    info.pushConstantRangeCount = pushBytes > 0 ? 1 : 0;
    info.pPushConstantRanges = pushBytes > 0 ? &push : nullptr;
    VkPipelineLayout layout = VK_NULL_HANDLE;
    check(vk.vkCreatePipelineLayout(device, &info, nullptr, &layout), "vkCreatePipelineLayout");
    cleanup.push_back([this, layout] { vk.vkDestroyPipelineLayout(device, layout, nullptr); });
    return layout;
}

VkPipeline Renderer::State::graphicsPipeline(const PipelineSpec &spec) {
    VkPipelineShaderStageCreateInfo stages[2] = {{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO},
                                                 {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO}};
    stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
    stages[0].module = spec.vertex;
    stages[0].pName = "main";
    stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
    stages[1].module = spec.fragment;
    stages[1].pName = "main";
    stages[1].pSpecializationInfo = spec.specialization;
    VkPipelineVertexInputStateCreateInfo noInput{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    VkPipelineInputAssemblyStateCreateInfo assembly{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
    assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
    viewport.viewportCount = 1;
    viewport.scissorCount = 1;
    VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
    raster.polygonMode = VK_POLYGON_MODE_FILL;
    raster.cullMode = VK_CULL_MODE_NONE;
    raster.lineWidth = 1.0f;
    raster.depthBiasEnable = spec.depthBias ? VK_TRUE : VK_FALSE;
    raster.depthBiasConstantFactor = 1.25f;
    raster.depthBiasSlopeFactor = 1.75f;
    VkPipelineMultisampleStateCreateInfo multisample{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
    multisample.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
    VkPipelineDepthStencilStateCreateInfo depthState{VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO};
    depthState.depthTestEnable = spec.depthTest ? VK_TRUE : VK_FALSE;
    depthState.depthWriteEnable = spec.depthWrite ? VK_TRUE : VK_FALSE;
    depthState.depthCompareOp = VK_COMPARE_OP_LESS_OR_EQUAL;
    std::vector<VkPipelineColorBlendAttachmentState> blends(spec.colorAttachments);
    for (auto &blend : blends) {
        bool alpha = spec.blend == Blend::Alpha;
        blend.blendEnable = spec.blend != Blend::None ? VK_TRUE : VK_FALSE;
        blend.srcColorBlendFactor = alpha ? VK_BLEND_FACTOR_SRC_ALPHA : VK_BLEND_FACTOR_ONE;
        blend.dstColorBlendFactor = alpha ? VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA : VK_BLEND_FACTOR_ONE;
        blend.colorBlendOp = VK_BLEND_OP_ADD;
        blend.srcAlphaBlendFactor = VK_BLEND_FACTOR_ONE;
        blend.dstAlphaBlendFactor = alpha ? VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA : VK_BLEND_FACTOR_ONE;
        blend.alphaBlendOp = VK_BLEND_OP_ADD;
        blend.colorWriteMask =
            VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
    }
    VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
    blend.attachmentCount = spec.colorAttachments;
    blend.pAttachments = blends.data();
    VkDynamicState dynamicStates[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
    VkPipelineDynamicStateCreateInfo dynamicInfo{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
    dynamicInfo.dynamicStateCount = 2;
    dynamicInfo.pDynamicStates = dynamicStates;
    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.stageCount = spec.fragment != VK_NULL_HANDLE ? 2 : 1;
    info.pStages = stages;
    info.pVertexInputState = spec.input != nullptr ? spec.input : &noInput;
    info.pInputAssemblyState = &assembly;
    info.pViewportState = &viewport;
    info.pRasterizationState = &raster;
    info.pMultisampleState = &multisample;
    info.pDepthStencilState = &depthState;
    info.pColorBlendState = &blend;
    info.pDynamicState = &dynamicInfo;
    info.layout = spec.layout;
    info.renderPass = spec.renderPass;
    VkPipelineRenderingCreateInfo rendering{VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO};
    if (dynamic()) {
        rendering.colorAttachmentCount = static_cast<uint32_t>(spec.colorFormats.size());
        rendering.pColorAttachmentFormats = spec.colorFormats.data();
        rendering.depthAttachmentFormat = spec.depthFormat;
        info.pNext = &rendering;
        info.renderPass = VK_NULL_HANDLE;
    }
    VkPipeline pipeline = VK_NULL_HANDLE;
    // No pipeline cache: each pipeline compiles as a player's first sight of a shader does.
    check(vk.vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &info, nullptr, &pipeline),
          "vkCreateGraphicsPipelines");
    cleanup.push_back([this, pipeline] { vk.vkDestroyPipeline(device, pipeline, nullptr); });
    return pipeline;
}

void Renderer::State::createDescriptors() {
    sceneLayout = setLayout({{0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, 1, VK_SHADER_STAGE_VERTEX_BIT, nullptr},
                             {1, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 1, VK_SHADER_STAGE_VERTEX_BIT, nullptr}});
    materialLayout =
        setLayout({{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr}});

    // Per frame slot: the scene's, lighting's and particles' sets. Then one per texture, one per
    // bloom pass, one per image the post chain reads and the final pass's.
    auto slotCount = static_cast<uint32_t>(work.framesInFlight);
    auto textureCount = static_cast<uint32_t>(textures.size());
    auto bloomPasses = static_cast<uint32_t>(2 * kBloomLevels - 1);
    constexpr uint32_t postSources = 3;
    VkDescriptorPoolSize sizes[] = {
        {VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, slotCount},
        {VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 3 * slotCount},
        {VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, textureCount + 4 * slotCount + bloomPasses + postSources + 3},
    };
    VkDescriptorPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    poolInfo.maxSets = 3 * slotCount + textureCount + bloomPasses + postSources + 1;
    poolInfo.poolSizeCount = 3;
    poolInfo.pPoolSizes = sizes;
    check(vk.vkCreateDescriptorPool(device, &poolInfo, nullptr, &descriptorPool), "vkCreateDescriptorPool");
    cleanup.push_back([this] { vk.vkDestroyDescriptorPool(device, descriptorPool, nullptr); });

    for (const Image &texture : textures) {
        VkDescriptorSet set = allocateSet(materialLayout);
        writeImage(set, 0, texture.view, repeatSampler, readLayout(false));
        materialSets.push_back(set);
    }

    // Each draw's block of uniform data, laid out per frame slot.
    VkDeviceSize alignment = std::max<VkDeviceSize>(properties.limits.minUniformBufferOffsetAlignment, 16);
    drawStride = (static_cast<VkDeviceSize>(work.uniformBytes) + alignment - 1) / alignment * alignment;
    VkDeviceSize slotBytes = drawStride * std::max<size_t>(draws.size(), 1);
    drawUniforms = createBuffer(slotBytes * slotCount, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true);
    for (size_t mesh = 0; mesh < transforms.size(); ++mesh) {
        std::vector<uint8_t> block(static_cast<size_t>(work.uniformBytes), 0);
        std::memcpy(block.data(), transforms[mesh].data(), kModelBytes);
        // The translated shaders take the texture's index from the block, after the matrix.
        if (work.shaderShape == kTranslatedShaders) {
            auto texture = static_cast<float>(meshTextures[mesh]);
            std::memcpy(block.data() + kModelBytes, &texture, sizeof texture);
        }
        drawBlocks.push_back(block);
    }

    for (uint32_t i = 0; i < slotCount; ++i) {
        Slot slot;
        slot.frameUniforms = createBuffer(kFrameUniformBytes, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true);
        slot.sceneSet = allocateSet(sceneLayout);
        writeBuffer(slot.sceneSet, 0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, drawUniforms.buffer, slotBytes * i,
                    static_cast<VkDeviceSize>(work.uniformBytes));
        writeBuffer(slot.sceneSet, 1, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, slot.frameUniforms.buffer, 0,
                    kFrameUniformBytes);
        slots.push_back(slot);
    }
    createFrameDescriptors();
}

void Renderer::State::createGbufferPipelines() {
    fullscreenVert = shader(kFullscreenVert, sizeof kFullscreenVert);
    gbufferLayout = pipelineLayout({sceneLayout, materialLayout}, 0, 0);
    BankSettings settings;
    settings.libraries = work.pipelineLibraries != 0;
    settings.backgroundThreads = work.backgroundThreads;
    settings.compileSlots = work.compileSlots;
    settings.prewarmThreads = work.prewarmThreads;
    bank = std::make_unique<PipelineBank>(vk, device, settings,
                                          [this](const PipelineKey &key) { return describePipeline(key); });
    // Before the layouts it builds with are destroyed.
    cleanup.push_back([this] { bank.reset(); });
    // The base set: a driver with prewarm threads compiles it during the warm-up, one without on
    // first need.
    bank->prewarm(keysUpTo(work.basePipelines));
}

namespace {

template <typename T>
void constant(std::vector<VkSpecializationMapEntry> &entries, std::vector<uint8_t> &data, uint32_t id, T value) {
    entries.push_back({id, static_cast<uint32_t>(data.size()), sizeof(T)});
    const auto *bytes = reinterpret_cast<const uint8_t *>(&value);
    data.insert(data.end(), bytes, bytes + sizeof(T));
}

} // namespace

PipelineDescription Renderer::State::describePipeline(const PipelineKey &key) const {
    PipelineDescription d;
    int material = key.material;
    if (work.shaderShape == kTranslatedShaders) {
        int kilobytes = moduleKilobytes(material, work.shaderKilobytesMin, work.shaderKilobytesMax);
        // One vertex module per material, so its prepass and its G-buffer draw compute the same
        // depth; a fragment module per material and variant, so every pipeline's differs.
        d.vertexCode = withSeed(translatedModule(Stage::Vertex, kilobytes), seedFor(material));
        Stage fragmentStage = key.variant == 0 ? Stage::Fragment : Stage::DepthFragment;
        d.fragmentCode = withSeed(translatedModule(fragmentStage, kilobytes), seedFor(material, key.variant));
        auto drawVec4s = static_cast<int32_t>(work.uniformBytes / 16);
        constant<VkBool32>(d.vertexEntries, d.vertexConstants, 0, VK_TRUE);
        constant<int32_t>(d.vertexEntries, d.vertexConstants, 2, drawVec4s);
        // Even materials always pass the alpha test, odd ones test greater or equal against 0.
        constexpr uint32_t always = 7, greaterOrEqual = 6;
        constant<uint32_t>(d.fragmentEntries, d.fragmentConstants, 1, material % 2 == 0 ? always : greaterOrEqual);
        constant<int32_t>(d.fragmentEntries, d.fragmentConstants, 2, drawVec4s);
        d.layout = translatedLayout;
    } else {
        d.vertexCode.assign(std::begin(kGbufferVert), std::end(kGbufferVert));
        d.fragmentCode.assign(std::begin(kGbufferFrag), std::end(kGbufferFrag));
        constant<int32_t>(d.fragmentEntries, d.fragmentConstants, 0, material);
        constant<int32_t>(d.fragmentEntries, d.fragmentConstants, 1, work.shaderSteps);
        d.layout = gbufferLayout;
    }
    const VertexLayout &layout = layouts[key.layout];
    d.bindings = layout.bindings;
    d.attributes = layout.attributes;
    d.dynamicStates = recorder->dynamicStates();
    // The prepass lays down depth; the G-buffer draws after it test equal and leave depth alone.
    bool prepass = key.variant == 1;
    d.depthWrite = prepass || !work.depthPrepass;
    d.depthCompare = !prepass && work.depthPrepass ? VK_COMPARE_OP_EQUAL : VK_COMPARE_OP_LESS_OR_EQUAL;
    if (prepass)
        d.color = work.depthOnlyBlend ? PipelineDescription::Color::BlendedAway : PipelineDescription::Color::Masked;
    d.renderPass = dynamic() ? VK_NULL_HANDLE : gbufferPasses[1][0];
    d.colorFormats = {kAlbedoFormat, kNormalFormat};
    d.depthFormat = kDepthFormat;
    return d;
}

void Renderer::State::createSlots() {
    uint32_t familyCount = 0;
    vk.vkGetPhysicalDeviceQueueFamilyProperties(gpu, &familyCount, nullptr);
    std::vector<VkQueueFamilyProperties> families(familyCount);
    vk.vkGetPhysicalDeviceQueueFamilyProperties(gpu, &familyCount, families.data());
    // Timestamps need both the queue's valid bits and the device's word that graphics has them.
    uint32_t validBits = families[family].timestampValidBits;
    timing = validBits > 0 && properties.limits.timestampComputeAndGraphics;
    timestampMask = validBits >= 64 ? ~0ULL : (1ULL << validBits) - 1;
    auto slotCount = static_cast<uint32_t>(slots.size());
    auto commandCount = static_cast<uint32_t>(std::clamp(work.submits, 1, passCount()));
    if (timing) {
        // A start and an end for each submit of each slot.
        VkQueryPoolCreateInfo queryInfo{VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO};
        queryInfo.queryType = VK_QUERY_TYPE_TIMESTAMP;
        queryInfo.queryCount = 2 * commandCount * slotCount;
        check(vk.vkCreateQueryPool(device, &queryInfo, nullptr, &queries), "vkCreateQueryPool");
        cleanup.push_back([this] { vk.vkDestroyQueryPool(device, queries, nullptr); });
    }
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

int Renderer::State::passCount() const {
    // The shadow map, the G-buffer, lighting, particles, bloom, the post chain, then tone mapping
    // and the HUD.
    return 1 + work.geometryPasses + 1 + 1 + (2 * kBloomLevels - 1) + work.postPasses + 1;
}

std::vector<Pass> Renderer::State::framePasses(int pipelinesInUse) {
    std::vector<Pass> passes;
    passes.push_back({false, [this](VkCommandBuffer commands) { recordShadow(commands); }});
    for (int pass = 0; pass < work.geometryPasses; ++pass)
        passes.push_back(
            {false,
             [this, pass, pipelinesInUse](VkCommandBuffer commands) { recordGbuffer(commands, pass, pipelinesInUse); },
             true});
    passes.push_back({false, [this](VkCommandBuffer commands) { recordLighting(commands); }});
    passes.push_back({false, [this](VkCommandBuffer commands) { recordParticles(commands); }});
    for (int pass = 0; pass < 2 * kBloomLevels - 1; ++pass)
        passes.push_back({false, [this, pass](VkCommandBuffer commands) { recordBloom(commands, pass); }});
    for (int pass = 0; pass < work.postPasses; ++pass)
        passes.push_back({false, [this, pass](VkCommandBuffer commands) { recordPost(commands, pass); }});
    // With presentCopy the final pass draws the slot's own image, and the present thread shows it.
    passes.push_back({work.presentCopy == 0, [this](VkCommandBuffer commands) { recordFinal(commands); }});
    return passes;
}

void Renderer::State::writeFrameUniforms(Slot &slot, const float *pose, float seconds) {
    Vec3 eye{pose[0], pose[1], pose[2]};
    Vec3 target{pose[3], pose[4], pose[5]};
    Mat4 projection = perspective(kFovY, static_cast<float>(work.width) / static_cast<float>(work.height), kNear, kFar);
    Mat4 viewProjection = projection * lookAt(eye, target, {0.0f, 1.0f, 0.0f});
    Mat4 inverse = viewProjection.inverse();
    float diagonal = (boundsMax - boundsMin).length();
    FrameUniforms frame{};
    std::memcpy(frame.viewProjection, viewProjection.m, sizeof frame.viewProjection);
    std::memcpy(frame.inverseViewProjection, inverse.m, sizeof frame.inverseViewProjection);
    std::memcpy(frame.lightViewProjection, lightViewProjection.m, sizeof frame.lightViewProjection);
    put(frame.light, light, kSunStrength);
    put(frame.eye, eye, seconds);
    frame.projection[0] = projection.m[0];
    frame.projection[1] = projection.m[5];
    frame.projection[2] = diagonal * kParticleSize;
    frame.projection[3] = diagonal * kShadowOffset;
    put(frame.boundsMin, boundsMin, 0.0f);
    put(frame.boundsMax, boundsMax, 0.0f);
    std::memcpy(slot.frameUniforms.mapped, &frame, sizeof frame);
}

Renderer::Renderer(ANativeWindow *window, const DriverPaths &paths, const SceneInput &scene)
    : state(std::make_unique<State>()) {
    State &s = *state;
    s.readScene(scene);
    s.createInstance(paths);
    s.createDevice(window);
    // Before anything else loads the CPU, so the probe times the driver alone.
    s.chooseSync();
    s.createSwapchain(window);
    s.uploadScene(scene);
    s.createTargets();
    if (s.dynamic()) {
        s.moveTargetsToGeneral();
    } else {
        s.createGbufferPasses();
        s.createFramePasses();
    }
    s.createDescriptors();
    s.createGeometry();
    s.createGbufferPipelines();
    s.createFramePipelines();
    s.createSlots();
    s.createSubmission();
    s.barrierPlan = barriersAtBoundaries(s.passCount(), s.work.barriers, s.dynamic());
}

Renderer::~Renderer() = default;

const std::string &Renderer::propertiesJson() const { return state->json; }

int Renderer::pipelinesBuilt() const { return state->bank->built(); }

std::vector<PipelineKey> Renderer::State::keysUpTo(int materials) const {
    std::vector<PipelineKey> keys;
    int layoutCount = work.vertexInput == kDynamicVertexInput ? 1 : work.vertexLayouts;
    int variantCount = work.depthPrepass ? 2 : 1;
    for (int material = 0; material < materials; ++material)
        for (int layout = 0; layout < layoutCount; ++layout)
            for (int variant = 0; variant < variantCount; ++variant)
                keys.push_back(
                    {static_cast<uint16_t>(material), static_cast<uint8_t>(layout), static_cast<uint8_t>(variant)});
    return keys;
}

void Renderer::buildPipelines() {
    State &s = *state;
    int before = s.bank->built();
    for (const PipelineKey &key : s.keysUpTo(s.work.pipelines))
        s.bank->get(key, true);
    __android_log_print(ANDROID_LOG_INFO, kTag, "built %d pipelines between the passes, %d in all",
                        s.bank->built() - before, s.bank->built());
}

void Renderer::State::chooseSync() {
    if (work.sync == kTimelineSync)
        syncMode = SyncMode::Timeline;
    if (work.sync != kProbedTimelineSync)
        return;
    bool waits = fenceQueryWaits(vk, device, queue, family);
    syncMode = waits ? SyncMode::HostTimeline : SyncMode::Timeline;
    __android_log_print(ANDROID_LOG_INFO, kTag, "%s",
                        waits ? "the fence query waits for the GPU, so the host signals the timeline"
                              : "the fence query doesn't wait, so the GPU signals the timeline");
}

void Renderer::State::createSubmission() {
    submission = std::make_unique<Submission>(vk, device, queue, syncMode);
    if (work.recordingThread != 0)
        recordingWorker = std::make_unique<Worker>("muninn-record");
    if (work.presentCopy == 0)
        return;
    presentWorker = std::make_unique<Worker>("muninn-present");
    for (Slot &slot : slots) {
        VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        poolInfo.queueFamilyIndex = family;
        check(vk.vkCreateCommandPool(device, &poolInfo, nullptr, &slot.copyPool), "vkCreateCommandPool");
        VkCommandPool pool = slot.copyPool;
        cleanup.push_back([this, pool] { vk.vkDestroyCommandPool(device, pool, nullptr); });
        VkCommandBufferAllocateInfo allocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        allocation.commandPool = slot.copyPool;
        allocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocation.commandBufferCount = 1;
        check(vk.vkAllocateCommandBuffers(device, &allocation, &slot.copyCommands), "vkAllocateCommandBuffers");
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        check(vk.vkCreateFence(device, &fenceInfo, nullptr, &slot.copyFence), "vkCreateFence");
        VkFence fence = slot.copyFence;
        cleanup.push_back([this, fence] { vk.vkDestroyFence(device, fence, nullptr); });
    }
}

void Renderer::State::rethrowThreads() {
    for (Worker *worker : {recordingWorker.get(), presentWorker.get()})
        if (worker != nullptr && !worker->failure().empty())
            throw Failure{worker->failure()};
    std::string signalled = submission->failure();
    if (!signalled.empty())
        throw Failure{signalled};
}

void Renderer::State::waitForSlot(Slot &slot) {
    if (!slot.used)
        return;
    // A frame that builds its own pipelines takes as long as they do, so the wait gives up only when
    // the recording thread has built nothing for 10 seconds.
    if (recordingWorker) {
        int built = bank->built();
        while (!recordingWorker->waitFor(slot.recordTicket, kWaitNs)) {
            if (bank->built() == built)
                throw Failure{"the recording thread didn't finish a frame within 10 seconds"};
            built = bank->built();
        }
    }
    if (presentWorker && !presentWorker->waitFor(slot.copyTicket, kWaitNs))
        throw Failure{"the present thread didn't show a frame within 10 seconds"};
    rethrowThreads();
    if (submission->mode() != SyncMode::Fence) {
        if (!submission->wait(slot.lastValue, kWaitNs))
            throw Failure{"the GPU didn't finish a frame within 10 seconds"};
        return;
    }
    VkFence fences[2] = {slot.fence, slot.copyFence};
    VkResult waited = vk.vkWaitForFences(device, presentWorker ? 2 : 1, fences, VK_TRUE, kWaitNs);
    if (waited == VK_TIMEOUT)
        throw Failure{"the GPU didn't finish a frame within 10 seconds"};
    check(waited, "vkWaitForFences");
}

void Renderer::State::recordFrame(uint32_t slotIndex, const std::vector<Pass> &passes, bool reuse) {
    recordingSlot = slotIndex;
    Slot &slot = slots[slotIndex];
    size_t segments = slot.commands.size();
    auto stampCount = static_cast<uint32_t>(2 * segments);
    uint32_t firstStamp = stampCount * slotIndex;
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    size_t next = 0;
    uint64_t frameValue = 0;
    for (size_t segment = 0; segment < segments; ++segment) {
        size_t end = passes.size() * (segment + 1) / segments;
        VkCommandBuffer commands = slot.commands[segment];
        bool presents = false;
        for (size_t p = next; p < end; ++p)
            presents = presents || passes[p].presents;
        if (presents) {
            VkResult acquired =
                vk.vkAcquireNextImageKHR(device, swapchain, kWaitNs, slot.acquired, VK_NULL_HANDLE, &slot.image);
            if (acquired == VK_TIMEOUT)
                throw Failure{"the window didn't free an image within 10 seconds"};
            if (acquired != VK_SUBOPTIMAL_KHR)
                check(acquired, "vkAcquireNextImageKHR");
        }
        vk.vkBeginCommandBuffer(commands, &begin);
        auto stamp = static_cast<uint32_t>(firstStamp + 2 * segment);
        if (timing) {
            if (segment == 0)
                vk.vkCmdResetQueryPool(commands, queries, firstStamp, stampCount);
            vk.vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, queries, stamp);
        }
        if (segment == 0)
            beginQueries(commands, slot, reuse);
        // A new command buffer, or a pass whose pipelines lack the dynamic state, leaves it undefined.
        bool afterGeometry = false;
        for (; next < end; ++next) {
            fullBarriers(commands, barrierPlan[next]);
            if (passes[next].geometry && !afterGeometry)
                recorder->forgetAll();
            afterGeometry = passes[next].geometry;
            passes[next].record(commands);
        }
        bool lastSegment = segment + 1 == segments;
        if (timing)
            vk.vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, queries, stamp + 1);
        check(vk.vkEndCommandBuffer(commands), "vkEndCommandBuffer");

        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &commands;
        // Everything in the submit that draws to the image waits for it, its first timestamp too, so
        // the time the display holds the image stays out of the frame's GPU time.
        VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
        if (presents) {
            submit.waitSemaphoreCount = 1;
            submit.pWaitSemaphores = &slot.acquired;
            submit.pWaitDstStageMask = &waitStage;
        }
        if (lastSegment && !presentWorker) {
            submit.signalSemaphoreCount = 1;
            submit.pSignalSemaphores = &rendered[slot.image];
        }
        bool fenced = lastSegment && submission->mode() == SyncMode::Fence;
        uint64_t value = submission->submit(submit, fenced ? slot.fence : VK_NULL_HANDLE);
        if (lastSegment)
            frameValue = value;
    }
    slot.lastValue = frameValue;
    if (presentWorker) {
        slot.copyTicket =
            presentWorker->post([this, slotIndex, frameValue] { copyToSwapchain(slotIndex, frameValue); });
        return;
    }
    VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    present.waitSemaphoreCount = 1;
    present.pWaitSemaphores = &rendered[slot.image];
    present.swapchainCount = 1;
    present.pSwapchains = &swapchain;
    present.pImageIndices = &slot.image;
    VkResult presented = submission->present(present);
    if (presented != VK_SUBOPTIMAL_KHR)
        check(presented, "vkQueuePresentKHR");
}

void Renderer::State::copyToSwapchain(uint32_t slotIndex, uint64_t frameValue) {
    Slot &slot = slots[slotIndex];
    SyncMode mode = submission->mode();
    // Peanuts waits for the frame on the CPU, except with the host's timeline when the game says not
    // to; then the copy waits for the frame's value on the GPU.
    bool waitHere = work.presentWaitsWithHostTimeline != 0 || mode != SyncMode::HostTimeline;
    if (waitHere && mode == SyncMode::Fence) {
        VkResult waited = vk.vkWaitForFences(device, 1, &slot.fence, VK_TRUE, kWaitNs);
        if (waited == VK_TIMEOUT)
            throw Failure{"the GPU didn't finish a frame within 10 seconds"};
        check(waited, "vkWaitForFences");
    } else if (waitHere && !submission->wait(frameValue, kWaitNs)) {
        throw Failure{"the GPU didn't finish a frame within 10 seconds"};
    }
    VkResult acquired =
        vk.vkAcquireNextImageKHR(device, swapchain, kWaitNs, slot.acquired, VK_NULL_HANDLE, &slot.image);
    if (acquired == VK_TIMEOUT)
        throw Failure{"the window didn't free an image within 10 seconds"};
    if (acquired != VK_SUBOPTIMAL_KHR)
        check(acquired, "vkAcquireNextImageKHR");

    check(vk.vkResetCommandPool(device, slot.copyPool, 0), "vkResetCommandPool");
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    VkCommandBuffer commands = slot.copyCommands;
    vk.vkBeginCommandBuffer(commands, &begin);
    const Image &output = outputs[slotIndex];
    VkImageLayout outputLayout = dynamic() ? VK_IMAGE_LAYOUT_GENERAL : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
    VkImageMemoryBarrier toCopy[2] = {{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER},
                                      {VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER}};
    for (auto &barrier : toCopy) {
        barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    }
    // The final pass's writes before the copy reads them; with the CPU's wait, no semaphore orders them.
    toCopy[0].image = output.image;
    toCopy[0].oldLayout = toCopy[0].newLayout = outputLayout;
    toCopy[0].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    toCopy[0].dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
    toCopy[1].image = swapImages[slot.image];
    toCopy[1].oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    toCopy[1].newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    toCopy[1].dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT,
                            VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 2, toCopy);
    VkImageBlit region{};
    region.srcSubresource = region.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    region.srcOffsets[1] =
        region.dstOffsets[1] = {static_cast<int32_t>(swapExtent.width), static_cast<int32_t>(swapExtent.height), 1};
    vk.vkCmdBlitImage(commands, output.image, outputLayout, swapImages[slot.image],
                      VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, VK_FILTER_NEAREST);
    VkImageMemoryBarrier toPresent = toCopy[1];
    toPresent.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    toPresent.newLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    toPresent.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    toPresent.dstAccessMask = 0;
    vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0, 0,
                            nullptr, 0, nullptr, 1, &toPresent);
    check(vk.vkEndCommandBuffer(commands), "vkEndCommandBuffer");

    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    submit.commandBufferCount = 1;
    submit.pCommandBuffers = &commands;
    VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
    submit.waitSemaphoreCount = 1;
    submit.pWaitSemaphores = &slot.acquired;
    submit.pWaitDstStageMask = &waitStage;
    submit.signalSemaphoreCount = 1;
    submit.pSignalSemaphores = &rendered[slot.image];
    VkFence fence = VK_NULL_HANDLE;
    if (mode == SyncMode::Fence) {
        check(vk.vkResetFences(device, 1, &slot.copyFence), "vkResetFences");
        fence = slot.copyFence;
    }
    uint64_t value = submission->submit(submit, fence, waitHere ? 0 : frameValue, VK_PIPELINE_STAGE_TRANSFER_BIT);
    if (mode != SyncMode::Fence)
        slot.lastValue = value;
    VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    present.waitSemaphoreCount = 1;
    present.pWaitSemaphores = &rendered[slot.image];
    present.swapchainCount = 1;
    present.pSwapchains = &swapchain;
    present.pImageIndices = &slot.image;
    VkResult presented = submission->present(present);
    if (presented != VK_SUBOPTIMAL_KHR)
        check(presented, "vkQueuePresentKHR");
}

int64_t Renderer::frame(const float *pose, int pipelinesInUse, float seconds) {
    State &s = *state;
    s.rethrowThreads();
    auto slotIndex = static_cast<uint32_t>(s.frameIndex % s.slots.size());
    Slot &slot = s.slots[slotIndex];
    s.waitForSlot(slot);

    size_t segments = slot.commands.size();
    auto stampCount = static_cast<uint32_t>(2 * segments);
    uint32_t firstStamp = stampCount * slotIndex;
    int64_t gpuNs = kNoTiming;
    if (slot.used && s.timing) {
        std::vector<uint64_t> stamps(stampCount);
        if (s.vk.vkGetQueryPoolResults(s.device, s.queries, firstStamp, stampCount, stamps.size() * sizeof(uint64_t),
                                       stamps.data(), sizeof(uint64_t), VK_QUERY_RESULT_64_BIT) == VK_SUCCESS) {
            uint64_t ticks = busyTicks(stamps, s.timestampMask);
            gpuNs = static_cast<int64_t>(static_cast<double>(ticks) * s.properties.limits.timestampPeriod);
        }
    }
    if (s.submission->mode() == SyncMode::Fence)
        check(s.vk.vkResetFences(s.device, 1, &slot.fence), "vkResetFences");
    check(s.vk.vkResetCommandPool(s.device, slot.pool, 0), "vkResetCommandPool");
    if (slot.drawPool != VK_NULL_HANDLE)
        check(s.vk.vkResetDescriptorPool(s.device, slot.drawPool, 0), "vkResetDescriptorPool");

    s.writeFrameUniforms(slot, pose, seconds);
    VkDeviceSize slotBytes = s.drawStride * s.draws.size();
    uint8_t *blocks = s.drawUniforms.mapped + slotBytes * slotIndex;
    for (size_t d = 0; d < s.draws.size(); ++d)
        std::memcpy(blocks + s.drawStride * d, s.drawBlocks[s.draws[d].mesh].data(), s.drawBlocks[0].size());

    std::vector<Pass> passes = s.framePasses(std::max(pipelinesInUse, 1));
    // With the recording thread, the frame returns once its recording is queued. Whether the slot ran
    // before goes with the job, since the frame thread marks it used meanwhile.
    bool reuse = slot.used;
    if (s.recordingWorker)
        slot.recordTicket =
            s.recordingWorker->post([&s, slotIndex, passes, reuse] { s.recordFrame(slotIndex, passes, reuse); });
    else
        s.recordFrame(slotIndex, passes, reuse);
    slot.used = true;
    s.frameIndex += 1;
    return gpuNs;
}
