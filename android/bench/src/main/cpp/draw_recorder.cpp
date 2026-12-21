#include "draw_recorder.h"

#include <algorithm>
#include <array>

namespace render {

std::vector<VertexLayout> vertexLayouts(int count, uint32_t stride) {
    std::array<VkVertexInputAttributeDescription, 3> attributes = {{
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32B32_SFLOAT, 12},
        {2, 0, VK_FORMAT_R32G32_SFLOAT, 24},
    }};
    std::vector<VertexLayout> out;
    for (int layout = 0; layout < count; ++layout) {
        VertexLayout next;
        next.bindings = {{0, stride, VK_VERTEX_INPUT_RATE_VERTEX}};
        next.attributes.assign(attributes.begin(), attributes.end());
        out.push_back(next);
        // The next order of the three, so up to six layouts differ.
        std::next_permutation(attributes.begin(), attributes.end(),
                              [](const auto &a, const auto &b) { return a.location < b.location; });
    }
    return out;
}

DrawRecorder::DrawRecorder(const Vk &vk, RecorderSettings settings, std::vector<VertexLayout> layouts)
    : vk(vk), settings(settings), layouts(std::move(layouts)), filter(settings.filter) {
    for (const VertexLayout &layout : this->layouts) {
        std::vector<VkVertexInputBindingDescription2EXT> bindings;
        for (const auto &binding : layout.bindings) {
            VkVertexInputBindingDescription2EXT out{VK_STRUCTURE_TYPE_VERTEX_INPUT_BINDING_DESCRIPTION_2_EXT};
            out.binding = binding.binding;
            out.stride = binding.stride;
            out.inputRate = binding.inputRate;
            out.divisor = 1;
            bindings.push_back(out);
        }
        std::vector<VkVertexInputAttributeDescription2EXT> attributes;
        for (const auto &attribute : layout.attributes) {
            VkVertexInputAttributeDescription2EXT out{VK_STRUCTURE_TYPE_VERTEX_INPUT_ATTRIBUTE_DESCRIPTION_2_EXT};
            out.location = attribute.location;
            out.binding = attribute.binding;
            out.format = attribute.format;
            out.offset = attribute.offset;
            attributes.push_back(out);
        }
        dynamicBindings.push_back(bindings);
        dynamicAttributes.push_back(attributes);
    }
}

std::vector<VkDynamicState> DrawRecorder::dynamicStates() const {
    std::vector<VkDynamicState> states = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
    if (settings.dynamicState)
        states.insert(states.end(), {
                                        VK_DYNAMIC_STATE_CULL_MODE,
                                        VK_DYNAMIC_STATE_FRONT_FACE,
                                        VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY,
                                        VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE,
                                        VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE,
                                        VK_DYNAMIC_STATE_DEPTH_COMPARE_OP,
                                        VK_DYNAMIC_STATE_DEPTH_BOUNDS_TEST_ENABLE,
                                        VK_DYNAMIC_STATE_STENCIL_TEST_ENABLE,
                                        VK_DYNAMIC_STATE_STENCIL_OP,
                                        VK_DYNAMIC_STATE_DEPTH_BIAS_ENABLE,
                                        VK_DYNAMIC_STATE_RASTERIZER_DISCARD_ENABLE,
                                        VK_DYNAMIC_STATE_PRIMITIVE_RESTART_ENABLE,
                                    });
    if (settings.dynamicVertexInput)
        states.push_back(VK_DYNAMIC_STATE_VERTEX_INPUT_EXT);
    return states;
}

void DrawRecorder::beginPass(VkCommandBuffer commands) {
    if (!settings.resetDepthStencil)
        return;
    // vka_draw.c sets these at every pass begin, then forgets them, so each draw sets them again.
    DrawState fresh;
    vk.vkCmdSetDepthTestEnable(commands, fresh.depthTest);
    vk.vkCmdSetDepthWriteEnable(commands, fresh.depthWrite);
    vk.vkCmdSetDepthCompareOp(commands, static_cast<VkCompareOp>(fresh.depthCompare));
    vk.vkCmdSetDepthBoundsTestEnable(commands, fresh.depthBoundsTest);
    vk.vkCmdSetStencilTestEnable(commands, fresh.stencilTest);
    auto op = static_cast<VkStencilOp>(fresh.stencilOp);
    vk.vkCmdSetStencilOp(commands, VK_STENCIL_FACE_FRONT_AND_BACK, op, op, op, VK_COMPARE_OP_ALWAYS);
    vk.vkCmdSetDepthBiasEnable(commands, fresh.depthBias);
    filter.forgetDepthStencil();
}

void DrawRecorder::apply(VkCommandBuffer commands, const DrawState &state) {
    if (!settings.dynamicState)
        return;
    uint32_t set = filter.changes(state);
    if (set & kCullMode)
        vk.vkCmdSetCullMode(commands, static_cast<VkCullModeFlags>(state.cullMode));
    if (set & kFrontFace)
        vk.vkCmdSetFrontFace(commands, static_cast<VkFrontFace>(state.frontFace));
    if (set & kTopology)
        vk.vkCmdSetPrimitiveTopology(commands, static_cast<VkPrimitiveTopology>(state.topology));
    if (set & kDepthTest)
        vk.vkCmdSetDepthTestEnable(commands, state.depthTest);
    if (set & kDepthWrite)
        vk.vkCmdSetDepthWriteEnable(commands, state.depthWrite);
    if (set & kDepthCompare)
        vk.vkCmdSetDepthCompareOp(commands, static_cast<VkCompareOp>(state.depthCompare));
    if (set & kDepthBoundsTest)
        vk.vkCmdSetDepthBoundsTestEnable(commands, state.depthBoundsTest);
    if (set & kStencilTest)
        vk.vkCmdSetStencilTestEnable(commands, state.stencilTest);
    if (set & kStencilOp) {
        auto op = static_cast<VkStencilOp>(state.stencilOp);
        vk.vkCmdSetStencilOp(commands, VK_STENCIL_FACE_FRONT_AND_BACK, op, op, op, VK_COMPARE_OP_ALWAYS);
    }
    if (set & kDepthBias)
        vk.vkCmdSetDepthBiasEnable(commands, state.depthBias);
    if (set & kRasterizerDiscard)
        vk.vkCmdSetRasterizerDiscardEnable(commands, state.rasterizerDiscard);
    if (set & kPrimitiveRestart)
        vk.vkCmdSetPrimitiveRestartEnable(commands, state.primitiveRestart);
    if ((set & kVertexLayout) && settings.dynamicVertexInput) {
        auto layout = static_cast<size_t>(state.vertexLayout);
        vk.vkCmdSetVertexInputEXT(
            commands, static_cast<uint32_t>(dynamicBindings[layout].size()), dynamicBindings[layout].data(),
            static_cast<uint32_t>(dynamicAttributes[layout].size()), dynamicAttributes[layout].data());
    }
}

} // namespace render
