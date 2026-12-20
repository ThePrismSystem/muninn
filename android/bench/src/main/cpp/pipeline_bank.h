// Material pipelines built the way Peanuts Native builds them: whole, or fast-linked from stage
// libraries with an optimised whole pipeline swapped in later; on the drawing thread or on
// background threads, with a cap on compiles at once; and prewarmed ahead of need.
#pragma once

#include <condition_variable>
#include <cstdint>
#include <deque>
#include <functional>
#include <map>
#include <mutex>
#include <set>
#include <string>
#include <thread>
#include <tuple>
#include <vector>

#include "vulkan_table.h"

namespace render {

/** A material pipeline: its vertex layout is 0 when vertex input is dynamic state. */
struct PipelineKey {
    uint16_t material = 0;
    uint8_t layout = 0;
    // 0 the G-buffer, 1 the depth prepass.
    uint8_t variant = 0;

    bool operator<(const PipelineKey &other) const {
        return std::tie(material, layout, variant) < std::tie(other.material, other.layout, other.variant);
    }
};

/** Everything a key's pipeline is built from, as the renderer describes it. */
struct PipelineDescription {
    std::vector<uint32_t> vertexCode;
    // Empty for a pipeline with no fragment shader.
    std::vector<uint32_t> fragmentCode;
    std::vector<VkSpecializationMapEntry> vertexEntries, fragmentEntries;
    std::vector<uint8_t> vertexConstants, fragmentConstants;
    std::vector<VkVertexInputBindingDescription> bindings;
    std::vector<VkVertexInputAttributeDescription> attributes;
    std::vector<VkDynamicState> dynamicStates;
    VkPipelineLayout layout = VK_NULL_HANDLE;
    // Null under dynamic rendering, which takes the formats instead.
    VkRenderPass renderPass = VK_NULL_HANDLE;
    std::vector<VkFormat> colorFormats;
    VkFormat depthFormat = VK_FORMAT_UNDEFINED;
    bool depthWrite = true;
    VkCompareOp depthCompare = VK_COMPARE_OP_LESS_OR_EQUAL;
    // Colour written, masked off, or blended away (ZERO, ONE) with every channel written.
    enum class Color { Write, Masked, BlendedAway } color = Color::Write;
};

struct BankSettings {
    bool libraries = false;
    int backgroundThreads = 0;
    int compileSlots = 4;
    int prewarmThreads = 0;
};

class PipelineBank {
  public:
    using Describe = std::function<PipelineDescription(const PipelineKey &)>;

    PipelineBank(const Vk &vk, VkDevice device, BankSettings settings, Describe describe);
    ~PipelineBank();
    PipelineBank(const PipelineBank &) = delete;
    PipelineBank &operator=(const PipelineBank &) = delete;

    /**
     * The key's pipeline, the optimised one once it exists. On a miss with background threads it
     * queues the build and returns VK_NULL_HANDLE, and the draw is skipped; without them it builds
     * here. Throws Failure when a build failed, here or on another thread.
     */
    VkPipeline get(const PipelineKey &key, bool wait = false);
    /** From now on, a pipeline not yet built is skipped: get returns VK_NULL_HANDLE for it. */
    void stop();
    /** Queues [keys] for the prewarm threads; does nothing without them. */
    void prewarm(const std::vector<PipelineKey> &keys);
    /** How many keys have had a pipeline ready, optimised ones not counted again. */
    int built() const;

  private:
    enum class Part { VertexInput, PreRasterization, FragmentShader, FragmentOutput };
    struct LibraryKey {
        Part part;
        PipelineKey key;
        bool operator<(const LibraryKey &other) const { return std::tie(part, key) < std::tie(other.part, other.key); }
    };

    VkPipeline create(const PipelineDescription &description, const void *next, VkPipelineCreateFlags flags,
                      uint32_t libraryParts);
    VkPipeline whole(const PipelineKey &key, bool frame);
    VkPipeline library(const LibraryKey &library, bool frame);
    VkPipeline link(const PipelineKey &key, const std::vector<VkPipeline> &libraries);
    std::vector<LibraryKey> librariesOf(const PipelineKey &key) const;
    /** Builds the key's pipeline as a frame build would, and makes it ready. */
    VkPipeline makeReady(const PipelineKey &key, bool frame);
    void ready(const PipelineKey &key, VkPipeline pipeline);
    void enterGate(bool frame);
    void leaveGate();
    void fail(const std::string &reason);
    void frameWorker();
    void prewarmWorker();
    void optimiser();

    const Vk &vk;
    VkDevice device;
    BankSettings settings;
    Describe describe;

    mutable std::mutex lock;
    std::condition_variable changed;
    std::map<PipelineKey, VkPipeline> pipelines;
    std::map<LibraryKey, VkPipeline> libraries;
    std::set<PipelineKey> building;
    std::set<LibraryKey> buildingLibraries;
    std::deque<PipelineKey> frameQueue, prewarmQueue, optimiseQueue;
    // Pipelines replaced by optimised ones; a recorded frame may still use them.
    std::vector<VkPipeline> retired;
    int frameBuilds = 0;
    int builtCount = 0;
    std::string failure;
    bool stopping = false;
    bool abandoned = false;

    std::mutex gateLock;
    std::condition_variable gateChanged;
    int compiling = 0;
    int framesWaiting = 0;

    std::vector<std::thread> threads;
};

} // namespace render
