// Which per-draw state a draw sets. Peanuts Native tracks what it last set and skips what hasn't
// changed, except on drivers where its filter is off. Header only, with no Vulkan, so a host
// compiler can test it.
#pragma once

#include <cstdint>

namespace render {

/** The dynamic state a geometry draw sets; the enums hold Vulkan's values. */
struct DrawState {
    int cullMode = 0;  // VK_CULL_MODE_NONE
    int frontFace = 0; // VK_FRONT_FACE_COUNTER_CLOCKWISE
    int topology = 3;  // VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST
    bool depthTest = true;
    bool depthWrite = true;
    int depthCompare = 3; // VK_COMPARE_OP_LESS_OR_EQUAL
    bool depthBoundsTest = false;
    bool stencilTest = false;
    int stencilOp = 0; // VK_STENCIL_OP_KEEP, for every case
    bool depthBias = false;
    bool rasterizerDiscard = false;
    bool primitiveRestart = false;
    int vertexLayout = 0;
};

constexpr uint32_t kCullMode = 1u << 0, kFrontFace = 1u << 1, kTopology = 1u << 2, kDepthTest = 1u << 3,
                   kDepthWrite = 1u << 4, kDepthCompare = 1u << 5, kDepthBoundsTest = 1u << 6, kStencilTest = 1u << 7,
                   kStencilOp = 1u << 8, kDepthBias = 1u << 9, kRasterizerDiscard = 1u << 10,
                   kPrimitiveRestart = 1u << 11, kVertexLayout = 1u << 12;
/** The seven depth and stencil states Peanuts forgets at every pass's start. */
constexpr uint32_t kDepthStencilState =
    kDepthTest | kDepthWrite | kDepthCompare | kDepthBoundsTest | kStencilTest | kStencilOp | kDepthBias;
constexpr uint32_t kAllDrawState = (1u << 13) - 1;

class StateFilter {
  public:
    explicit StateFilter(bool on) : on(on) {}

    /** The fields [next] has to set: those that changed, or all of them with the filter off. */
    uint32_t changes(const DrawState &next) {
        uint32_t out = on ? unknown : kAllDrawState;
        if (on && (unknown & kAllDrawState) != kAllDrawState) {
            out |= next.cullMode != last.cullMode ? kCullMode : 0;
            out |= next.frontFace != last.frontFace ? kFrontFace : 0;
            out |= next.topology != last.topology ? kTopology : 0;
            out |= next.depthTest != last.depthTest ? kDepthTest : 0;
            out |= next.depthWrite != last.depthWrite ? kDepthWrite : 0;
            out |= next.depthCompare != last.depthCompare ? kDepthCompare : 0;
            out |= next.depthBoundsTest != last.depthBoundsTest ? kDepthBoundsTest : 0;
            out |= next.stencilTest != last.stencilTest ? kStencilTest : 0;
            out |= next.stencilOp != last.stencilOp ? kStencilOp : 0;
            out |= next.depthBias != last.depthBias ? kDepthBias : 0;
            out |= next.rasterizerDiscard != last.rasterizerDiscard ? kRasterizerDiscard : 0;
            out |= next.primitiveRestart != last.primitiveRestart ? kPrimitiveRestart : 0;
            out |= next.vertexLayout != last.vertexLayout ? kVertexLayout : 0;
        }
        last = next;
        unknown = 0;
        return out;
    }

    /** After the depth and stencil states were set outside the filter, at a pass's start. */
    void forgetDepthStencil() { unknown |= kDepthStencilState; }
    /** After a new command buffer or a pipeline without the dynamic state. */
    void forgetAll() { unknown = kAllDrawState; }

  private:
    bool on;
    DrawState last;
    uint32_t unknown = kAllDrawState;
};

} // namespace render
