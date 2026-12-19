// The geometry passes: each draw's pipeline, dynamic state, descriptors and occlusion query, in
// the plain frame's way or Peanuts Native's.

#include <cstring>
#include <mutex>
#include <string>

#include "frame_plan.h"
#include "renderer_state.h"
#include "shader_shape.h"

using namespace render;

namespace {

// The translated shaders' support block and constants, as translated_bindings.glsl declares them.
constexpr VkDeviceSize kSupportBytes = 32;
constexpr uint32_t kConstantVec4s = 256;
constexpr VkDeviceSize kConstantBytes = kConstantVec4s * 16;

/** The one process-wide lock Peanuts takes around descriptor pushes and updates on old Qualcomm drivers. */
std::mutex &descriptorLock() {
    static std::mutex lock;
    return lock;
}

VkDescriptorSetLayoutBinding bufferBinding(uint32_t binding, VkDescriptorType type) {
    return {binding, type, 1, VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
}

} // namespace

void Renderer::State::createGeometry() {
    bool baked = work.vertexInput != kDynamicVertexInput;
    layouts = vertexLayouts(work.vertexLayouts, static_cast<uint32_t>(kVertexBytes));
    for (size_t d = 0; d < draws.size(); ++d)
        drawLayouts.push_back(static_cast<uint8_t>(mix(static_cast<uint32_t>(d)) % work.vertexLayouts));
    RecorderSettings settings;
    settings.dynamicState = work.dynamicState != 0;
    settings.filter = work.dynamicStateFilter != 0;
    settings.dynamicVertexInput = !baked;
    settings.resetDepthStencil = work.resetDepthStencil != 0;
    recorder = std::make_unique<DrawRecorder>(vk, settings, layouts);

    queryOf.assign(draws.size(), -1);
    std::vector<int> queried = queriedDraws(static_cast<int>(draws.size()), work.occlusionQueries);
    for (size_t q = 0; q < queried.size(); ++q)
        queryOf[static_cast<size_t>(queried[q])] = static_cast<int>(q);
    for (Slot &slot : slots) {
        if (queried.empty())
            break;
        VkQueryPoolCreateInfo info{VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO};
        info.queryType = VK_QUERY_TYPE_OCCLUSION;
        info.queryCount = static_cast<uint32_t>(queried.size());
        check(vk.vkCreateQueryPool(device, &info, nullptr, &slot.occlusion), "vkCreateQueryPool");
        VkQueryPool pool = slot.occlusion;
        cleanup.push_back([this, pool] { vk.vkDestroyQueryPool(device, pool, nullptr); });
        slot.occlusionCount = info.queryCount;
    }
    if (work.shaderShape == kTranslatedShaders)
        createTranslatedDescriptors();
}

void Renderer::State::createTranslatedDescriptors() {
    // Set 0: the support block, the constants, the draw's block and the frame's uniforms.
    VkDescriptorSetLayoutBinding buffers[] = {
        bufferBinding(0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER),
        bufferBinding(1, VK_DESCRIPTOR_TYPE_STORAGE_BUFFER),
        bufferBinding(2, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER),
        bufferBinding(3, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER),
    };
    VkDescriptorSetLayoutCreateInfo bufferInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    if (work.descriptors == kPushDescriptors)
        bufferInfo.flags = VK_DESCRIPTOR_SET_LAYOUT_CREATE_PUSH_DESCRIPTOR_BIT_KHR;
    bufferInfo.bindingCount = 4;
    bufferInfo.pBindings = buffers;
    check(vk.vkCreateDescriptorSetLayout(device, &bufferInfo, nullptr, &translatedSetLayout),
          "vkCreateDescriptorSetLayout");
    cleanup.push_back([this] { vk.vkDestroyDescriptorSetLayout(device, translatedSetLayout, nullptr); });

    // Set 1: every texture, in an update-after-bind array the size of the work's slots, and one sampler.
    auto slotCount = static_cast<uint32_t>(work.bindlessSlots);
    if (textures.size() > slotCount)
        throw Failure{"the work's " + std::to_string(slotCount) + " texture slots can't hold the scene's " +
                      std::to_string(textures.size()) + " textures"};
    VkDescriptorSetLayoutBinding bindless[] = {
        {0, VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE, slotCount, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr},
        {1, VK_DESCRIPTOR_TYPE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr},
    };
    VkDescriptorBindingFlags bindlessFlags[] = {
        VK_DESCRIPTOR_BINDING_UPDATE_AFTER_BIND_BIT | VK_DESCRIPTOR_BINDING_PARTIALLY_BOUND_BIT, 0};
    VkDescriptorSetLayoutBindingFlagsCreateInfo flagsInfo{
        VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_BINDING_FLAGS_CREATE_INFO};
    flagsInfo.bindingCount = 2;
    flagsInfo.pBindingFlags = bindlessFlags;
    VkDescriptorSetLayoutCreateInfo bindlessInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    bindlessInfo.pNext = &flagsInfo;
    bindlessInfo.flags = VK_DESCRIPTOR_SET_LAYOUT_CREATE_UPDATE_AFTER_BIND_POOL_BIT;
    bindlessInfo.bindingCount = 2;
    bindlessInfo.pBindings = bindless;
    check(vk.vkCreateDescriptorSetLayout(device, &bindlessInfo, nullptr, &bindlessSetLayout),
          "vkCreateDescriptorSetLayout");
    cleanup.push_back([this] { vk.vkDestroyDescriptorSetLayout(device, bindlessSetLayout, nullptr); });
    translatedLayout = pipelineLayout({translatedSetLayout, bindlessSetLayout}, 0, 0);

    VkDescriptorPoolSize bindlessSizes[] = {{VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE, slotCount},
                                            {VK_DESCRIPTOR_TYPE_SAMPLER, 1}};
    VkDescriptorPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    poolInfo.flags = VK_DESCRIPTOR_POOL_CREATE_UPDATE_AFTER_BIND_BIT;
    poolInfo.maxSets = 1;
    poolInfo.poolSizeCount = 2;
    poolInfo.pPoolSizes = bindlessSizes;
    check(vk.vkCreateDescriptorPool(device, &poolInfo, nullptr, &bindlessPool), "vkCreateDescriptorPool");
    cleanup.push_back([this] { vk.vkDestroyDescriptorPool(device, bindlessPool, nullptr); });
    VkDescriptorSetAllocateInfo allocation{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    allocation.descriptorPool = bindlessPool;
    allocation.descriptorSetCount = 1;
    allocation.pSetLayouts = &bindlessSetLayout;
    check(vk.vkAllocateDescriptorSets(device, &allocation, &bindlessSet), "vkAllocateDescriptorSets");
    // The scene's textures in the first slots, written once; the rest stay unbound.
    std::vector<VkDescriptorImageInfo> images;
    for (const Image &texture : textures)
        images.push_back({VK_NULL_HANDLE, texture.view, readLayout(false)});
    VkDescriptorImageInfo sampler{repeatSampler, VK_NULL_HANDLE, VK_IMAGE_LAYOUT_UNDEFINED};
    VkWriteDescriptorSet writes[2] = {{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET},
                                      {VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET}};
    writes[0].dstSet = bindlessSet;
    writes[0].dstBinding = 0;
    writes[0].descriptorCount = static_cast<uint32_t>(images.size());
    writes[0].descriptorType = VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE;
    writes[0].pImageInfo = images.data();
    writes[1].dstSet = bindlessSet;
    writes[1].dstBinding = 1;
    writes[1].descriptorCount = 1;
    writes[1].descriptorType = VK_DESCRIPTOR_TYPE_SAMPLER;
    writes[1].pImageInfo = &sampler;
    vk.vkUpdateDescriptorSets(device, 2, writes, 0, nullptr);

    supportBuffer = createBuffer(kSupportBytes, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true);
    // Render scale 1, alpha reference 0.
    float support[8] = {1.0f, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f};
    std::memcpy(supportBuffer.mapped, support, sizeof support);
    constantsBuffer = createBuffer(kConstantBytes, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, true);
    std::vector<float> constants(kConstantVec4s * 4);
    for (size_t i = 0; i < constants.size(); ++i)
        constants[i] = static_cast<float>(mix(static_cast<uint32_t>(i)) >> 8) / static_cast<float>(1u << 24);
    std::memcpy(constantsBuffer.mapped, constants.data(), kConstantBytes);

    if (work.descriptors != kSetsPerDraw)
        return;
    // A set for each draw of a frame, the prepass's too, from the slot's own pool.
    auto sets = static_cast<uint32_t>(draws.size() * (work.depthPrepass ? 2 : 1));
    VkDescriptorPoolSize drawSizes[] = {{VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 3 * sets},
                                        {VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, sets}};
    for (Slot &slot : slots) {
        VkDescriptorPoolCreateInfo drawPoolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        drawPoolInfo.maxSets = sets;
        drawPoolInfo.poolSizeCount = 2;
        drawPoolInfo.pPoolSizes = drawSizes;
        check(vk.vkCreateDescriptorPool(device, &drawPoolInfo, nullptr, &slot.drawPool), "vkCreateDescriptorPool");
        VkDescriptorPool pool = slot.drawPool;
        cleanup.push_back([this, pool] { vk.vkDestroyDescriptorPool(device, pool, nullptr); });
    }
}

void Renderer::State::writeDrawSet(VkCommandBuffer commands, Slot &slot, size_t draw, bool everyBinding) {
    VkDeviceSize slotBytes = drawStride * draws.size();
    VkDeviceSize slotIndex = frameIndex % slots.size();
    VkDescriptorBufferInfo infos[4] = {
        {supportBuffer.buffer, 0, kSupportBytes},
        {constantsBuffer.buffer, 0, kConstantBytes},
        {drawUniforms.buffer, slotBytes * slotIndex + drawStride * draw, static_cast<VkDeviceSize>(work.uniformBytes)},
        {slot.frameUniforms.buffer, 0, kFrameUniformBytes},
    };
    VkWriteDescriptorSet writes[4];
    for (uint32_t binding = 0; binding < 4; ++binding) {
        writes[binding] = {VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
        writes[binding].dstBinding = binding;
        writes[binding].descriptorCount = 1;
        writes[binding].descriptorType =
            binding == 1 ? VK_DESCRIPTOR_TYPE_STORAGE_BUFFER : VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
        writes[binding].pBufferInfo = &infos[binding];
    }
    std::unique_lock<std::mutex> held(descriptorLock(), std::defer_lock);
    if (work.descriptorLock != 0)
        held.lock();
    if (work.descriptors == kPushDescriptors) {
        // Peanuts pushes all four at a pass's start, then only the draw's block.
        const VkWriteDescriptorSet *first = everyBinding ? writes : &writes[2];
        vk.vkCmdPushDescriptorSetKHR(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, translatedLayout, 0,
                                     everyBinding ? 4 : 1, first);
        return;
    }
    VkDescriptorSetAllocateInfo allocation{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    allocation.descriptorPool = slot.drawPool;
    allocation.descriptorSetCount = 1;
    allocation.pSetLayouts = &translatedSetLayout;
    VkDescriptorSet set = VK_NULL_HANDLE;
    check(vk.vkAllocateDescriptorSets(device, &allocation, &set), "vkAllocateDescriptorSets");
    for (VkWriteDescriptorSet &write : writes)
        write.dstSet = set;
    vk.vkUpdateDescriptorSets(device, 4, writes, 0, nullptr);
    if (held.owns_lock())
        held.unlock();
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, translatedLayout, 0, 1, &set, 0, nullptr);
}

void Renderer::State::beginQueries(VkCommandBuffer commands, Slot &slot) {
    if (slot.occlusion == VK_NULL_HANDLE)
        return;
    if (slot.used) {
        // Read as Peanuts reads them: without waiting, a result not in yet left for another frame.
        std::vector<uint64_t> results(slot.occlusionCount);
        VkResult read =
            vk.vkGetQueryPoolResults(device, slot.occlusion, 0, slot.occlusionCount, results.size() * sizeof(uint64_t),
                                     results.data(), sizeof(uint64_t), VK_QUERY_RESULT_64_BIT);
        if (read != VK_NOT_READY)
            check(read, "vkGetQueryPoolResults");
    }
    vk.vkCmdResetQueryPool(commands, slot.occlusion, 0, slot.occlusionCount);
}

void Renderer::State::recordGbuffer(VkCommandBuffer commands, int pass, int pipelinesInUse) {
    size_t drawCount = draws.size();
    auto passes = static_cast<size_t>(work.geometryPasses);
    size_t first = drawCount * static_cast<size_t>(pass) / passes;
    size_t end = drawCount * static_cast<size_t>(pass + 1) / passes;
    bool clears = pass == 0;
    bool last = pass == work.geometryPasses - 1;
    VkClearValue clearValues[3] = {};
    clearValues[1].color = {{0.5f, 0.5f, 0.5f, 1.0f}};
    clearValues[2].depthStencil = {1.0f, 0};
    PassTarget target;
    target.renderPass = gbufferPasses[clears ? 1 : 0][last ? 1 : 0];
    target.framebuffer = gbufferFramebuffer;
    target.extent = {static_cast<uint32_t>(work.width), static_cast<uint32_t>(work.height)};
    if (clears)
        target.clears.assign(clearValues, clearValues + 3);
    target.colors = {{albedo.view, clears, clearValues[0]}, {normals.view, clears, clearValues[1]}};
    target.depth = {depth.view, clears, clearValues[2]};
    beginPass(commands, target);
    VkViewport view{0.0f, 0.0f, static_cast<float>(work.width), static_cast<float>(work.height), 0.0f, 1.0f};
    VkRect2D area{{0, 0}, target.extent};
    vk.vkCmdSetViewport(commands, 0, 1, &view);
    vk.vkCmdSetScissor(commands, 0, 1, &area);
    VkDeviceSize zero = 0;
    vk.vkCmdBindVertexBuffers(commands, 0, 1, &vertices.buffer, &zero);
    vk.vkCmdBindIndexBuffer(commands, indices.buffer, 0, VK_INDEX_TYPE_UINT32);
    recorder->beginPass(commands);

    Slot &slot = slots[frameIndex % slots.size()];
    bool translated = work.shaderShape == kTranslatedShaders;
    bool baked = work.vertexInput != kDynamicVertexInput;
    if (translated) {
        vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, translatedLayout, 1, 1, &bindlessSet, 0,
                                   nullptr);
        if (work.descriptors == kPushDescriptors)
            writeDrawSet(commands, slot, first, true);
    }
    // With the prepass, every draw first lays down its depth, then draws where it's equal.
    std::vector<int> variants = work.depthPrepass ? std::vector<int>{1, 0} : std::vector<int>{0};
    for (int variant : variants) {
        VkPipeline bound = VK_NULL_HANDLE;
        int boundTexture = -1;
        for (size_t d = first; d < end; ++d) {
            auto material = static_cast<uint16_t>(static_cast<int>(d) % pipelinesInUse);
            auto layout = static_cast<uint8_t>(baked ? drawLayouts[d] : 0);
            // A pipeline still building in the background skips its draws until it's ready.
            VkPipeline pipeline = bank->get({material, layout, static_cast<uint8_t>(variant)});
            if (pipeline == VK_NULL_HANDLE)
                continue;
            if (pipeline != bound) {
                bound = pipeline;
                vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, bound);
            }
            DrawState state;
            state.vertexLayout = drawLayouts[d];
            state.depthWrite = variant == 1 || !work.depthPrepass;
            state.depthCompare = variant == 0 && work.depthPrepass ? VK_COMPARE_OP_EQUAL : VK_COMPARE_OP_LESS_OR_EQUAL;
            recorder->apply(commands, state);
            const DrawInfo &draw = draws[d];
            if (translated) {
                writeDrawSet(commands, slot, d, false);
            } else {
                int texture = meshTextures[draw.mesh];
                if (texture != boundTexture) {
                    boundTexture = texture;
                    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, gbufferLayout, 1, 1,
                                               &materialSets[static_cast<size_t>(texture)], 0, nullptr);
                }
                auto offset = static_cast<uint32_t>(drawStride * d);
                vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, gbufferLayout, 0, 1,
                                           &slot.sceneSet, 1, &offset);
            }
            int query = variant == 0 ? queryOf[d] : -1;
            if (query >= 0)
                vk.vkCmdBeginQuery(commands, slot.occlusion, static_cast<uint32_t>(query), 0);
            vk.vkCmdDrawIndexed(commands, draw.indexCount, 1, draw.firstIndex, draw.vertexOffset, 0);
            if (query >= 0)
                vk.vkCmdEndQuery(commands, slot.occlusion, static_cast<uint32_t>(query));
        }
    }
    endPass(commands);
}
