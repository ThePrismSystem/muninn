// The translated shaders the build generates, and the seeds and sizes that make each material's
// copy its own; see shader_shape.h.
#pragma once

#include <cstdint>
#include <vector>

#include "shader_shape.h"

namespace render {

enum class Stage { Vertex, Fragment, DepthFragment };

/**
 * The translated template for [stage] at the smallest size of [kilobytes] or more, else the
 * largest. Safe to call from any thread.
 */
const std::vector<uint32_t> &translatedModule(Stage stage, int kilobytes);

} // namespace render
