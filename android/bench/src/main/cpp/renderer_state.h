// What the renderer holds between calls, shared by renderer.cpp (the driver, the scene and the
// G-buffer) and frame_passes.cpp (shadows, lighting, particles, bloom and the final pass).
#pragma once

#include <array>
#include <functional>
#include <memory>
#include <string>
#include <vector>

#include "draw_recorder.h"
#include "driver.h"
#include "math.h"
#include "pipeline_bank.h"
#include "renderer.h"
#include "submission.h"

namespace render {

constexpr VkFormat kAlbedoFormat = VK_FORMAT_R8G8B8A8_UNORM;
constexpr VkFormat kNormalFormat = VK_FORMAT_A2B10G10R10_UNORM_PACK32;
constexpr VkFormat kDepthFormat = VK_FORMAT_D32_SFLOAT;
constexpr VkFormat kHdrFormat = VK_FORMAT_R16G16B16A16_SFLOAT;
constexpr VkFormat kTextureFormat = VK_FORMAT_ASTC_8x8_SRGB_BLOCK;
constexpr uint32_t kShadowSize = 2048;
constexpr int kBloomLevels = 4;
constexpr VkDeviceSize kVertexBytes = 32;
constexpr uint32_t kFrameUniformBytes = 512;

// The work's enums, as NativeScene.kt packs their ordinals.
enum RenderApiKind : int { kRenderPass = 0, kDynamicRendering = 1 };
enum DescriptorKind : int { kMaterialSets = 0, kPushDescriptors = 1, kSetsPerDraw = 2 };
enum VertexInputKind : int { kBakedVertexInput = 0, kDynamicVertexInput = 1 };
enum SyncKind : int { kFenceSync = 0, kTimelineSync = 1, kProbedTimelineSync = 2 };
enum ShaderShapeKind : int { kPlainShaders = 0, kTranslatedShaders = 1 };

/** The work's fields, in NativeScene.kt's order; booleans are 0 or 1. */
struct Work {
    int width, height, presentMode, swapchainImages, framesInFlight, geometryPasses, pipelines, shaderSteps,
        uniformBytes, submits;
    int renderApi, generalLayouts, postPasses, barriers, descriptors, descriptorLock, bindlessSlots, dynamicState,
        dynamicStateFilter, vertexInput, vertexLayouts, resetDepthStencil, depthPrepass, depthOnlyBlend,
        pipelineLibraries, backgroundThreads, compileSlots, prewarmThreads, basePipelines, occlusionQueries, sync,
        recordingThread, presentCopy, presentWaitsWithHostTimeline, shaderShape, shaderKilobytesMin, shaderKilobytesMax;
};

constexpr size_t kWorkInts = 37;
static_assert(sizeof(Work) == kWorkInts * sizeof(int), "Work holds one int per packed field");

struct DrawInfo {
    uint32_t firstIndex, indexCount;
    int32_t vertexOffset;
    uint32_t mesh;
};

struct MeshRange {
    uint32_t firstIndex = 0, indexCount = 0;
    int32_t vertexOffset = 0;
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
    uint32_t width = 0, height = 0;
};

/** One frame in flight: its commands, its fence and the per-frame uniforms and sets. */
struct Slot {
    VkCommandPool pool = VK_NULL_HANDLE;
    std::vector<VkCommandBuffer> commands;
    VkFence fence = VK_NULL_HANDLE;
    VkSemaphore acquired = VK_NULL_HANDLE;
    Buffer frameUniforms;
    VkDescriptorSet sceneSet = VK_NULL_HANDLE;
    VkDescriptorSet lightingSet = VK_NULL_HANDLE;
    VkDescriptorSet particleSet = VK_NULL_HANDLE;
    // The translated shaders' per-draw sets, when the work allocates one for each draw.
    VkDescriptorPool drawPool = VK_NULL_HANDLE;
    VkQueryPool occlusion = VK_NULL_HANDLE;
    uint32_t occlusionCount = 0;
    // The swapchain image the frame drew or was copied into.
    uint32_t image = 0;
    // The timeline value that marks the slot's last work done, its copy's when there is one.
    uint64_t lastValue = 0;
    // The recording and present threads' jobs for the slot's last frame.
    uint64_t recordTicket = 0, copyTicket = 0;
    VkFence copyFence = VK_NULL_HANDLE;
    VkCommandPool copyPool = VK_NULL_HANDLE;
    VkCommandBuffer copyCommands = VK_NULL_HANDLE;
    bool used = false;
};

/** One render pass of a frame. The pass that draws to the swapchain needs the image first. */
struct Pass {
    bool presents;
    std::function<void(VkCommandBuffer)> record;
    // A geometry pass draws with the dynamic state the other passes' pipelines leave undefined.
    bool geometry = false;
};

enum class Blend { None, Additive, Alpha };

/** A graphics pipeline's choices; everything else is the same for every pipeline here. */
struct PipelineSpec {
    VkShaderModule vertex = VK_NULL_HANDLE;
    VkShaderModule fragment = VK_NULL_HANDLE;
    const VkSpecializationInfo *specialization = nullptr;
    const VkPipelineVertexInputStateCreateInfo *input = nullptr;
    VkPrimitiveTopology topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    uint32_t colorAttachments = 1;
    Blend blend = Blend::None;
    bool depthTest = false;
    bool depthWrite = false;
    bool depthBias = false;
    VkPipelineLayout layout = VK_NULL_HANDLE;
    VkRenderPass renderPass = VK_NULL_HANDLE;
    // What a pipeline for dynamic rendering draws to, in place of the render pass.
    std::vector<VkFormat> colorFormats;
    VkFormat depthFormat = VK_FORMAT_UNDEFINED;
};

/** One image a pass draws to with dynamic rendering: cleared on its first pass of a frame, else loaded. */
struct TargetImage {
    VkImageView view = VK_NULL_HANDLE;
    bool clear = false;
    VkClearValue clearValue{};
};

/** What one pass draws to: its render pass and framebuffer, or its images for dynamic rendering. */
struct PassTarget {
    VkRenderPass renderPass = VK_NULL_HANDLE;
    VkFramebuffer framebuffer = VK_NULL_HANDLE;
    std::vector<VkClearValue> clears;
    std::vector<TargetImage> colors;
    TargetImage depth;
    VkExtent2D extent{};
};

/** The frame's uniform block, as the shaders declare it (std140). */
struct FrameUniforms {
    float viewProjection[16];
    float inverseViewProjection[16];
    float lightViewProjection[16];
    float light[4];      // xyz: the way the light shines; w: its strength
    float eye[4];        // xyz: the camera; w: seconds since the pass began
    float projection[4]; // x, y: the projection's scale; z: a particle's size; w: the shadow's normal offset
    float boundsMin[4];
    float boundsMax[4];
};

void check(VkResult result, const char *call);

VkAttachmentDescription attachment(VkFormat format, VkAttachmentLoadOp load, VkImageLayout initial,
                                   VkImageLayout final);

} // namespace render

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
    // The lower of the instance's and the device's Vulkan versions.
    uint32_t apiVersion = VK_API_VERSION_1_0;
    VkPhysicalDeviceMemoryProperties memory{};
    std::string json;

    render::Work work{};
    std::vector<int> meshTextures;
    std::vector<std::array<float, 16>> transforms;
    std::vector<render::DrawInfo> draws;
    std::vector<render::MeshRange> meshRanges;
    std::vector<render::TextureInfo> textureInfos;
    Vec3 light{0.0f, -1.0f, 0.0f};
    Vec3 boundsMin{}, boundsMax{};

    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    VkFormat swapFormat = VK_FORMAT_UNDEFINED;
    VkExtent2D swapExtent{};
    bool encodeGamma = false;
    std::vector<VkImage> swapImages;
    std::vector<VkImageView> swapViews;
    std::vector<VkFramebuffer> swapFramebuffers;
    std::vector<VkSemaphore> rendered;

    render::Buffer vertices, indices, drawUniforms;
    VkDeviceSize drawStride = 0;
    std::vector<std::vector<uint8_t>> drawBlocks;
    std::vector<render::Image> textures;
    VkSampler repeatSampler = VK_NULL_HANDLE, clampSampler = VK_NULL_HANDLE, nearestSampler = VK_NULL_HANDLE,
              shadowSampler = VK_NULL_HANDLE;
    render::Image albedo, normals, depth;

    // G-buffer passes by (clears, last): the first clears, the last leaves the targets readable.
    VkRenderPass gbufferPasses[2][2] = {};
    VkFramebuffer gbufferFramebuffer = VK_NULL_HANDLE;
    VkDescriptorSetLayout sceneLayout = VK_NULL_HANDLE, materialLayout = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool = VK_NULL_HANDLE;
    std::vector<VkDescriptorSet> materialSets;
    VkPipelineLayout gbufferLayout = VK_NULL_HANDLE;
    // geometry.cpp. The translated shaders' layout: set 0 their buffers, set 1 the bindless textures.
    VkPipelineLayout translatedLayout = VK_NULL_HANDLE;
    VkDescriptorSetLayout translatedSetLayout = VK_NULL_HANDLE, bindlessSetLayout = VK_NULL_HANDLE;
    VkDescriptorPool bindlessPool = VK_NULL_HANDLE;
    VkDescriptorSet bindlessSet = VK_NULL_HANDLE;
    render::Buffer supportBuffer, constantsBuffer;
    std::unique_ptr<render::DrawRecorder> recorder;
    std::vector<render::VertexLayout> layouts;
    // Each draw's vertex layout, and its occlusion query or -1.
    std::vector<uint8_t> drawLayouts;
    std::vector<int> queryOf;
    VkShaderModule fullscreenVert = VK_NULL_HANDLE;
    std::unique_ptr<render::PipelineBank> bank;

    // The rest of the frame, in frame_passes.cpp.
    render::Image shadowMap, hdr;
    std::array<render::Image, render::kBloomLevels> bloom;
    // The post chain's two quarter-size images, drawn in turn.
    std::array<render::Image, 2> post;
    std::vector<VkDescriptorSet> postSets;
    VkPipeline postPipeline = VK_NULL_HANDLE;
    // How many full memory barriers go before each pass of a frame.
    std::vector<int> barrierPlan;
    // With presentCopy, each slot's own image the final pass draws, copied into the swapchain later.
    std::vector<render::Image> outputs;
    std::vector<VkFramebuffer> outputFramebuffers;
    VkRenderPass outputPass = VK_NULL_HANDLE;

    // submission.cpp's parts, made by createSubmission.
    render::SyncMode syncMode = render::SyncMode::Fence;
    std::unique_ptr<render::Submission> submission;
    std::unique_ptr<render::Worker> recordingWorker, presentWorker;
    // The slot whose frame is being recorded, on whichever thread records.
    uint32_t recordingSlot = 0;
    VkRenderPass shadowPass = VK_NULL_HANDLE, lightingPass = VK_NULL_HANDLE, particlePass = VK_NULL_HANDLE,
                 bloomDownPass = VK_NULL_HANDLE, bloomUpPass = VK_NULL_HANDLE, finalPass = VK_NULL_HANDLE;
    VkFramebuffer shadowFramebuffer = VK_NULL_HANDLE, lightingFramebuffer = VK_NULL_HANDLE,
                  particleFramebuffer = VK_NULL_HANDLE;
    std::array<VkFramebuffer, render::kBloomLevels> bloomFramebuffers{};
    VkDescriptorSetLayout lightingLayout = VK_NULL_HANDLE, particleLayout = VK_NULL_HANDLE,
                          imageLayout = VK_NULL_HANDLE, finalLayout = VK_NULL_HANDLE;
    std::vector<VkDescriptorSet> bloomSets;
    VkDescriptorSet finalSet = VK_NULL_HANDLE;
    VkPipelineLayout shadowLayout = VK_NULL_HANDLE, lightingPipelineLayout = VK_NULL_HANDLE,
                     particlePipelineLayout = VK_NULL_HANDLE, bloomLayout = VK_NULL_HANDLE,
                     finalPipelineLayout = VK_NULL_HANDLE, uiLayout = VK_NULL_HANDLE;
    VkPipeline shadowPipeline = VK_NULL_HANDLE, lightingPipeline = VK_NULL_HANDLE, particlePipeline = VK_NULL_HANDLE,
               bloomDownPipeline = VK_NULL_HANDLE, bloomUpPipeline = VK_NULL_HANDLE, tonemapPipeline = VK_NULL_HANDLE,
               uiPipeline = VK_NULL_HANDLE;
    Mat4 lightViewProjection = Mat4::identity();
    std::vector<Mat4> shadowMatrices;

    VkQueryPool queries = VK_NULL_HANDLE;
    bool timing = false;
    uint64_t timestampMask = 0;
    std::vector<render::Slot> slots;
    uint64_t frameIndex = 0;

    // Run in reverse when the renderer goes, so each object goes before what it was made from.
    std::vector<std::function<void()>> cleanup;

    ~State();

    // renderer.cpp
    void readScene(const SceneInput &scene);
    void createInstance(const DriverPaths &paths);
    // device.cpp
    void createDevice(ANativeWindow *window);
    // renderer.cpp
    void createSwapchain(ANativeWindow *window);
    uint32_t memoryType(uint32_t bits, VkMemoryPropertyFlags wanted) const;
    render::Buffer createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, bool hostVisible);
    render::Image createImage(uint32_t width, uint32_t height, uint32_t levels, VkFormat format,
                              VkImageUsageFlags usage, VkImageAspectFlags aspect);
    VkSampler createSampler(const VkSamplerCreateInfo &info);
    void uploadScene(const SceneInput &scene);
    void createTargets();
    VkRenderPass createGbufferPass(bool clears, bool last);
    /** One subpass over [attachments]; the last is depth, in [depthLayout], unless that is undefined. */
    VkRenderPass createRenderPass(const std::vector<VkAttachmentDescription> &attachments, VkImageLayout depthLayout,
                                  const std::array<VkSubpassDependency, 2> &dependencies);
    VkFramebuffer createFramebuffer(VkRenderPass pass, const std::vector<VkImageView> &views, uint32_t width,
                                    uint32_t height);
    void createGbufferPasses();
    VkShaderModule shader(const uint32_t *code, size_t bytes);
    VkDescriptorSetLayout setLayout(const std::vector<VkDescriptorSetLayoutBinding> &bindings);
    VkDescriptorSet allocateSet(VkDescriptorSetLayout layout);
    void writeImage(VkDescriptorSet set, uint32_t binding, VkImageView view, VkSampler sampler,
                    VkImageLayout layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
    void writeBuffer(VkDescriptorSet set, uint32_t binding, VkDescriptorType type, VkBuffer buffer, VkDeviceSize offset,
                     VkDeviceSize range);
    VkPipelineLayout pipelineLayout(const std::vector<VkDescriptorSetLayout> &sets, VkShaderStageFlags pushStages,
                                    uint32_t pushBytes);
    VkPipeline graphicsPipeline(const render::PipelineSpec &spec);
    void createDescriptors();
    void createGbufferPipelines();
    /** What material pipeline [key] is built from, for the bank; safe on any thread. */
    render::PipelineDescription describePipeline(const render::PipelineKey &key) const;
    void createSlots();
    int passCount() const;
    std::vector<render::Pass> framePasses(int pipelinesInUse);
    /** Runs the timeline probe when the work asks for it. */
    void chooseSync();
    void createSubmission();
    /** Every key for the first [materials] material pipelines: each layout and variant. */
    std::vector<render::PipelineKey> keysUpTo(int materials) const;
    /** Waits until the slot's last frame is recorded, copied and done on the GPU. */
    void waitForSlot(render::Slot &slot);
    void rethrowThreads();
    void recordFrame(uint32_t slotIndex, const std::vector<render::Pass> &passes, bool reuse);
    void copyToSwapchain(uint32_t slotIndex, uint64_t frameValue);
    void writeFrameUniforms(render::Slot &slot, const float *pose, float seconds);

    // geometry.cpp
    void createGeometry();
    void createTranslatedDescriptors();
    /** Set 0 for [draw]: pushed, every binding or the draw's block alone, or a fresh set. */
    void writeDrawSet(VkCommandBuffer commands, render::Slot &slot, size_t draw, bool everyBinding);
    /** Reads the slot's last occlusion results and resets its queries. */
    void beginQueries(VkCommandBuffer commands, render::Slot &slot, bool reuse);
    void recordGbuffer(VkCommandBuffer commands, int pass, int pipelinesInUse);

    bool dynamic() const { return work.renderApi == render::kDynamicRendering; }
    /** The layout a pass reads an image it drew in: GENERAL with dynamic rendering. */
    VkImageLayout readLayout(bool depthImage) const;

    // pass_target.cpp
    void beginPass(VkCommandBuffer commands, const render::PassTarget &target);
    void endPass(VkCommandBuffer commands);
    void fullBarriers(VkCommandBuffer commands, int count);
    void moveTargetsToGeneral();

    // frame_passes.cpp
    void recordPost(VkCommandBuffer commands, int pass);
    void createFrameTargets();
    void createFramePasses();
    void createFrameDescriptors();
    void createFramePipelines();
    void recordShadow(VkCommandBuffer commands);
    void recordLighting(VkCommandBuffer commands);
    void recordParticles(VkCommandBuffer commands);
    void recordBloom(VkCommandBuffer commands, int pass);
    void recordFinal(VkCommandBuffer commands);
};
