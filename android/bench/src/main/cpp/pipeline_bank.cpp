#include "pipeline_bank.h"

#include <algorithm>
#include <pthread.h>
#include <sys/resource.h>
#include <unistd.h>

#include "driver.h"

namespace render {

namespace {

// vka_pso.c runs its optimiser below the game's threads.
constexpr int kOptimiserNice = 10;

/** A shader module that lives as long as the build that needs it. */
class Module {
  public:
    Module(const Vk &vk, VkDevice device, const std::vector<uint32_t> *code) : vk(vk), device(device) {
        if (code == nullptr || code->empty())
            return;
        VkShaderModuleCreateInfo info{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        info.codeSize = code->size() * sizeof(uint32_t);
        info.pCode = code->data();
        VkResult result = vk.vkCreateShaderModule(device, &info, nullptr, &module);
        if (result != VK_SUCCESS)
            throw Failure{called("vkCreateShaderModule", result)};
    }
    ~Module() {
        if (module != VK_NULL_HANDLE)
            vk.vkDestroyShaderModule(device, module, nullptr);
    }
    Module(const Module &) = delete;
    Module &operator=(const Module &) = delete;

    VkShaderModule module = VK_NULL_HANDLE;

  private:
    const Vk &vk;
    VkDevice device;
};

bool has(const std::vector<VkDynamicState> &states, VkDynamicState state) {
    return std::find(states.begin(), states.end(), state) != states.end();
}

VkGraphicsPipelineLibraryFlagsEXT partFlag(int part) {
    constexpr VkGraphicsPipelineLibraryFlagsEXT flags[] = {
        VK_GRAPHICS_PIPELINE_LIBRARY_VERTEX_INPUT_INTERFACE_BIT_EXT,
        VK_GRAPHICS_PIPELINE_LIBRARY_PRE_RASTERIZATION_SHADERS_BIT_EXT,
        VK_GRAPHICS_PIPELINE_LIBRARY_FRAGMENT_SHADER_BIT_EXT,
        VK_GRAPHICS_PIPELINE_LIBRARY_FRAGMENT_OUTPUT_INTERFACE_BIT_EXT,
    };
    return flags[part];
}

} // namespace

PipelineBank::PipelineBank(const Vk &vk, VkDevice device, BankSettings settings, Describe describe)
    : vk(vk), device(device), settings(settings), describe(std::move(describe)) {
    for (int i = 0; i < settings.backgroundThreads; ++i)
        threads.emplace_back([this] { frameWorker(); });
    for (int i = 0; i < settings.prewarmThreads; ++i)
        threads.emplace_back([this] { prewarmWorker(); });
    if (settings.libraries)
        threads.emplace_back([this] { optimiser(); });
}

PipelineBank::~PipelineBank() {
    {
        std::lock_guard<std::mutex> held(lock);
        stopping = true;
    }
    changed.notify_all();
    for (std::thread &thread : threads)
        thread.join();
    for (const auto &[key, pipeline] : pipelines)
        vk.vkDestroyPipeline(device, pipeline, nullptr);
    for (VkPipeline pipeline : retired)
        vk.vkDestroyPipeline(device, pipeline, nullptr);
    for (const auto &[key, pipeline] : libraries)
        vk.vkDestroyPipeline(device, pipeline, nullptr);
}

VkPipeline PipelineBank::create(const PipelineDescription &d, const void *next, VkPipelineCreateFlags flags,
                                uint32_t libraryParts) {
    bool whole = libraryParts == 0;
    bool preRasterization = whole || (libraryParts & VK_GRAPHICS_PIPELINE_LIBRARY_PRE_RASTERIZATION_SHADERS_BIT_EXT);
    bool fragmentShader = whole || (libraryParts & VK_GRAPHICS_PIPELINE_LIBRARY_FRAGMENT_SHADER_BIT_EXT);
    Module vertex(vk, device, preRasterization ? &d.vertexCode : nullptr);
    Module fragment(vk, device, fragmentShader ? &d.fragmentCode : nullptr);

    VkSpecializationInfo vertexConstants{static_cast<uint32_t>(d.vertexEntries.size()), d.vertexEntries.data(),
                                         d.vertexConstants.size(), d.vertexConstants.data()};
    VkSpecializationInfo fragmentConstants{static_cast<uint32_t>(d.fragmentEntries.size()), d.fragmentEntries.data(),
                                           d.fragmentConstants.size(), d.fragmentConstants.data()};
    std::vector<VkPipelineShaderStageCreateInfo> stages;
    if (vertex.module != VK_NULL_HANDLE) {
        VkPipelineShaderStageCreateInfo stage{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
        stage.stage = VK_SHADER_STAGE_VERTEX_BIT;
        stage.module = vertex.module;
        stage.pName = "main";
        stage.pSpecializationInfo = d.vertexEntries.empty() ? nullptr : &vertexConstants;
        stages.push_back(stage);
    }
    if (fragment.module != VK_NULL_HANDLE) {
        VkPipelineShaderStageCreateInfo stage{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
        stage.stage = VK_SHADER_STAGE_FRAGMENT_BIT;
        stage.module = fragment.module;
        stage.pName = "main";
        stage.pSpecializationInfo = d.fragmentEntries.empty() ? nullptr : &fragmentConstants;
        stages.push_back(stage);
    }

    VkPipelineVertexInputStateCreateInfo input{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    input.vertexBindingDescriptionCount = static_cast<uint32_t>(d.bindings.size());
    input.pVertexBindingDescriptions = d.bindings.data();
    input.vertexAttributeDescriptionCount = static_cast<uint32_t>(d.attributes.size());
    input.pVertexAttributeDescriptions = d.attributes.data();
    VkPipelineInputAssemblyStateCreateInfo assembly{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
    assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
    VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
    viewport.viewportCount = has(d.dynamicStates, VK_DYNAMIC_STATE_VIEWPORT_WITH_COUNT) ? 0 : 1;
    viewport.scissorCount = has(d.dynamicStates, VK_DYNAMIC_STATE_SCISSOR_WITH_COUNT) ? 0 : 1;
    VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
    raster.polygonMode = VK_POLYGON_MODE_FILL;
    raster.cullMode = VK_CULL_MODE_NONE;
    raster.lineWidth = 1.0f;
    VkPipelineMultisampleStateCreateInfo multisample{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
    multisample.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
    VkPipelineDepthStencilStateCreateInfo depth{VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO};
    depth.depthTestEnable = VK_TRUE;
    depth.depthWriteEnable = d.depthWrite ? VK_TRUE : VK_FALSE;
    depth.depthCompareOp = d.depthCompare;
    std::vector<VkPipelineColorBlendAttachmentState> blends(d.colorFormats.size());
    for (auto &blend : blends) {
        bool away = d.color == PipelineDescription::Color::BlendedAway;
        blend.blendEnable = away ? VK_TRUE : VK_FALSE;
        blend.srcColorBlendFactor = blend.srcAlphaBlendFactor = away ? VK_BLEND_FACTOR_ZERO : VK_BLEND_FACTOR_ONE;
        blend.dstColorBlendFactor = blend.dstAlphaBlendFactor = away ? VK_BLEND_FACTOR_ONE : VK_BLEND_FACTOR_ZERO;
        blend.colorWriteMask = d.color == PipelineDescription::Color::Masked
                                   ? 0
                                   : VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT |
                                         VK_COLOR_COMPONENT_A_BIT;
    }
    VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
    blend.attachmentCount = static_cast<uint32_t>(blends.size());
    blend.pAttachments = blends.data();
    VkPipelineDynamicStateCreateInfo dynamic{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
    dynamic.dynamicStateCount = static_cast<uint32_t>(d.dynamicStates.size());
    dynamic.pDynamicStates = d.dynamicStates.data();

    VkPipelineRenderingCreateInfo rendering{VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO};
    rendering.pNext = next;
    rendering.colorAttachmentCount = static_cast<uint32_t>(d.colorFormats.size());
    rendering.pColorAttachmentFormats = d.colorFormats.data();
    rendering.depthAttachmentFormat = d.depthFormat;
    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.pNext = d.renderPass == VK_NULL_HANDLE ? static_cast<const void *>(&rendering) : next;
    info.flags = flags;
    info.stageCount = static_cast<uint32_t>(stages.size());
    info.pStages = stages.data();
    info.pVertexInputState = &input;
    info.pInputAssemblyState = &assembly;
    info.pViewportState = &viewport;
    info.pRasterizationState = &raster;
    info.pMultisampleState = &multisample;
    info.pDepthStencilState = &depth;
    info.pColorBlendState = &blend;
    info.pDynamicState = &dynamic;
    info.layout = d.layout;
    info.renderPass = d.renderPass;
    VkPipeline pipeline = VK_NULL_HANDLE;
    // No pipeline cache: each pipeline compiles as a player's first sight of a shader does.
    VkResult result = vk.vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &info, nullptr, &pipeline);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateGraphicsPipelines", result)};
    return pipeline;
}

void PipelineBank::enterGate(bool frame) {
    std::unique_lock<std::mutex> held(gateLock);
    if (frame)
        framesWaiting += 1;
    gateChanged.wait(held, [&] { return compiling < settings.compileSlots && (frame || framesWaiting == 0); });
    if (frame)
        framesWaiting -= 1;
    compiling += 1;
}

void PipelineBank::leaveGate() {
    {
        std::lock_guard<std::mutex> held(gateLock);
        compiling -= 1;
    }
    gateChanged.notify_all();
}

VkPipeline PipelineBank::whole(const PipelineKey &key, bool frame) {
    PipelineDescription description = describe(key);
    enterGate(frame);
    try {
        VkPipeline pipeline = create(description, nullptr, 0, 0);
        leaveGate();
        return pipeline;
    } catch (...) {
        leaveGate();
        throw;
    }
}

std::vector<PipelineBank::LibraryKey> PipelineBank::librariesOf(const PipelineKey &key) const {
    // The vertex input interface depends only on the layout and the output interface only on the
    // variant's attachments; the shader parts belong to each material and variant.
    PipelineKey shaders{key.material, 0, key.variant};
    return {
        {Part::VertexInput, {0, key.layout, 0}},
        {Part::PreRasterization, shaders},
        {Part::FragmentShader, shaders},
        {Part::FragmentOutput, {0, 0, key.variant}},
    };
}

VkPipeline PipelineBank::library(const LibraryKey &wanted, bool frame) {
    {
        std::unique_lock<std::mutex> held(lock);
        for (;;) {
            auto found = libraries.find(wanted);
            if (found != libraries.end())
                return found->second;
            if (buildingLibraries.count(wanted) == 0)
                break;
            changed.wait(held);
        }
        buildingLibraries.insert(wanted);
    }
    VkPipeline pipeline = VK_NULL_HANDLE;
    try {
        PipelineDescription description = describe(wanted.key);
        // Without RETAIN_LINK_TIME_OPTIMIZATION_INFO: Peanuts asks for it only once its probe adopts it.
        VkGraphicsPipelineLibraryCreateInfoEXT part{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_LIBRARY_CREATE_INFO_EXT};
        part.flags = partFlag(static_cast<int>(wanted.part));
        enterGate(frame);
        try {
            pipeline = create(description, &part, VK_PIPELINE_CREATE_LIBRARY_BIT_KHR, part.flags);
        } catch (...) {
            leaveGate();
            throw;
        }
        leaveGate();
    } catch (...) {
        {
            std::lock_guard<std::mutex> held(lock);
            buildingLibraries.erase(wanted);
        }
        changed.notify_all();
        throw;
    }
    {
        std::lock_guard<std::mutex> held(lock);
        libraries[wanted] = pipeline;
        buildingLibraries.erase(wanted);
    }
    changed.notify_all();
    return pipeline;
}

VkPipeline PipelineBank::link(const PipelineKey &key, const std::vector<VkPipeline> &parts) {
    VkPipelineLibraryCreateInfoKHR linked{VK_STRUCTURE_TYPE_PIPELINE_LIBRARY_CREATE_INFO_KHR};
    linked.libraryCount = static_cast<uint32_t>(parts.size());
    linked.pLibraries = parts.data();
    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.pNext = &linked;
    info.layout = describe(key).layout;
    VkPipeline pipeline = VK_NULL_HANDLE;
    VkResult result = vk.vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &info, nullptr, &pipeline);
    if (result != VK_SUCCESS)
        throw Failure{called("vkCreateGraphicsPipelines", result)};
    return pipeline;
}

VkPipeline PipelineBank::makeReady(const PipelineKey &key, bool frame) {
    if (!settings.libraries) {
        VkPipeline pipeline = whole(key, frame);
        ready(key, pipeline);
        return pipeline;
    }
    std::vector<VkPipeline> parts;
    for (const LibraryKey &part : librariesOf(key))
        parts.push_back(library(part, frame));
    VkPipeline pipeline = link(key, parts);
    ready(key, pipeline);
    {
        std::lock_guard<std::mutex> held(lock);
        optimiseQueue.push_back(key);
    }
    changed.notify_all();
    return pipeline;
}

void PipelineBank::ready(const PipelineKey &key, VkPipeline pipeline) {
    {
        std::lock_guard<std::mutex> held(lock);
        pipelines[key] = pipeline;
        building.erase(key);
        builtCount += 1;
    }
    changed.notify_all();
}

void PipelineBank::fail(const std::string &reason) {
    {
        std::lock_guard<std::mutex> held(lock);
        if (failure.empty())
            failure = reason;
    }
    changed.notify_all();
}

void PipelineBank::stop() {
    {
        std::lock_guard<std::mutex> held(lock);
        abandoned = true;
    }
    changed.notify_all();
}

VkPipeline PipelineBank::get(const PipelineKey &key, bool wait) {
    std::unique_lock<std::mutex> held(lock);
    if (!failure.empty())
        throw Failure{failure};
    auto found = pipelines.find(key);
    if (found != pipelines.end())
        return found->second;
    if (abandoned)
        return VK_NULL_HANDLE;
    bool linkHere = false;
    if (settings.libraries && building.count(key) == 0) {
        linkHere = true;
        for (const LibraryKey &part : librariesOf(key))
            linkHere = linkHere && libraries.count(part) > 0;
    }
    if (!linkHere && !wait && settings.backgroundThreads > 0) {
        if (building.count(key) == 0) {
            building.insert(key);
            frameQueue.push_back(key);
            held.unlock();
            changed.notify_all();
        }
        return VK_NULL_HANDLE;
    }
    // Here, the draw waits: for a build another thread has started, else for its own.
    while (!linkHere && building.count(key) > 0) {
        changed.wait(held);
        if (!failure.empty())
            throw Failure{failure};
        if (abandoned)
            return VK_NULL_HANDLE;
        found = pipelines.find(key);
        if (found != pipelines.end())
            return found->second;
    }
    building.insert(key);
    held.unlock();
    try {
        return makeReady(key, true);
    } catch (const Failure &failed) {
        fail(failed.reason);
        throw;
    }
}

void PipelineBank::prewarm(const std::vector<PipelineKey> &keys) {
    if (settings.prewarmThreads == 0)
        return;
    {
        std::lock_guard<std::mutex> held(lock);
        prewarmQueue.insert(prewarmQueue.end(), keys.begin(), keys.end());
    }
    changed.notify_all();
}

int PipelineBank::built() const {
    std::lock_guard<std::mutex> held(lock);
    return builtCount;
}

void PipelineBank::frameWorker() {
    for (;;) {
        PipelineKey key;
        {
            std::unique_lock<std::mutex> held(lock);
            changed.wait(held, [&] { return stopping || !frameQueue.empty(); });
            if (stopping)
                return;
            key = frameQueue.front();
            frameQueue.pop_front();
            frameBuilds += 1;
        }
        try {
            makeReady(key, true);
        } catch (const Failure &failed) {
            fail(failed.reason);
        }
        {
            std::lock_guard<std::mutex> held(lock);
            frameBuilds -= 1;
        }
        changed.notify_all();
    }
}

void PipelineBank::prewarmWorker() {
    for (;;) {
        PipelineKey key;
        {
            std::unique_lock<std::mutex> held(lock);
            changed.wait(held, [&] { return stopping || !prewarmQueue.empty(); });
            if (stopping)
                return;
            key = prewarmQueue.front();
            prewarmQueue.pop_front();
            if (pipelines.count(key) > 0 || building.count(key) > 0)
                continue;
            building.insert(key);
        }
        try {
            makeReady(key, false);
        } catch (const Failure &failed) {
            fail(failed.reason);
        }
    }
}

void PipelineBank::optimiser() {
    pthread_setname_np(pthread_self(), "vk-psopt");
    setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), kOptimiserNice);
    for (;;) {
        PipelineKey key;
        {
            std::unique_lock<std::mutex> held(lock);
            // It holds back while any draw's pipeline is queued or building.
            changed.wait(
                held, [&] { return stopping || (!optimiseQueue.empty() && frameQueue.empty() && frameBuilds == 0); });
            if (stopping)
                return;
            key = optimiseQueue.front();
            optimiseQueue.pop_front();
        }
        VkPipeline optimised = VK_NULL_HANDLE;
        try {
            optimised = whole(key, false);
        } catch (const Failure &failed) {
            fail(failed.reason);
            continue;
        }
        std::lock_guard<std::mutex> held(lock);
        VkPipeline &slot = pipelines[key];
        retired.push_back(slot);
        slot = optimised;
    }
}

} // namespace render
