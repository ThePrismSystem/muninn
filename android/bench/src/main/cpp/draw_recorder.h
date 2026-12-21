// A geometry draw's dynamic state, recorded as Peanuts Native records it: the Vulkan 1.3 state the
// filter says changed, the vertex layout as state when vertex input is dynamic, and the depth and
// stencil state set again at each pass's start.
#pragma once

#include <vector>

#include "state_filter.h"
#include "vulkan_table.h"

namespace render {

/** The scene's one interleaved vertex buffer, with its attributes declared in this layout's order. */
struct VertexLayout {
    std::vector<VkVertexInputBindingDescription> bindings;
    std::vector<VkVertexInputAttributeDescription> attributes;
};

/** [count] layouts of the position, normal and texture coordinate in a [stride]-byte vertex. */
std::vector<VertexLayout> vertexLayouts(int count, uint32_t stride);

struct RecorderSettings {
    bool dynamicState = false;
    bool filter = true;
    bool dynamicVertexInput = false;
    bool resetDepthStencil = false;
};

class DrawRecorder {
  public:
    DrawRecorder(const Vk &vk, RecorderSettings settings, std::vector<VertexLayout> layouts);

    /** The dynamic states a geometry pipeline declares. */
    std::vector<VkDynamicState> dynamicStates() const;
    /** At a geometry pass's start. */
    void beginPass(VkCommandBuffer commands);
    /** Before a draw, once its pipeline is bound. */
    void apply(VkCommandBuffer commands, const DrawState &state);
    /** After a new command buffer or a pipeline without the dynamic state. */
    void forgetAll() { filter.forgetAll(); }

  private:
    const Vk &vk;
    RecorderSettings settings;
    std::vector<VertexLayout> layouts;
    std::vector<std::vector<VkVertexInputBindingDescription2EXT>> dynamicBindings;
    std::vector<std::vector<VkVertexInputAttributeDescription2EXT>> dynamicAttributes;
    StateFilter filter;
};

} // namespace render
