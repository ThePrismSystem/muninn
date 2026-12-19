// The translated shaders' shape: how big each pipeline's shaders are, and the seed that makes
// every module's code its own. Header only, with no Vulkan, so a host compiler can test it.
#pragma once

#include <cstdint>
#include <vector>

#include "failure.h"

namespace render {

/** The float 1.2345678, the one constant each template multiplies by and a seed replaces. */
constexpr uint32_t kSeedBits = 0x3F9E0651u;

/**
 * [spirv] with its seed constant's value replaced by [seedBits]. Throws Failure unless the module
 * holds exactly one 32-bit OpConstant with the seed's value.
 */
inline std::vector<uint32_t> withSeed(const std::vector<uint32_t> &spirv, uint32_t seedBits) {
    constexpr uint32_t kOpConstant = 43;
    constexpr size_t kHeaderWords = 5;
    std::vector<uint32_t> out = spirv;
    size_t found = 0;
    int count = 0;
    for (size_t at = kHeaderWords; at < out.size();) {
        uint32_t words = out[at] >> 16;
        if (words == 0)
            throw Failure{"a shader's code is broken"};
        if ((out[at] & 0xffffu) == kOpConstant && words == 4 && at + 3 < out.size() && out[at + 3] == kSeedBits) {
            found = at + 3;
            count += 1;
        }
        at += words;
    }
    if (count != 1)
        throw Failure{"a translated shader has " + std::to_string(count) + " seed constants"};
    out[found] = seedBits;
    return out;
}

inline uint32_t mix(uint32_t x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

/**
 * The size of [pipeline]'s shaders in kilobytes, from [min] to [max]: min + (max - min) * u * u for
 * u spread over [0, 1) by the pipeline's number, so most shaders are small and a few are large,
 * as Peanuts' compile notes find in Switch games.
 */
inline int moduleKilobytes(int pipeline, int min, int max) {
    double u = static_cast<double>(mix(static_cast<uint32_t>(pipeline) + 1u) >> 8) / static_cast<double>(1u << 24);
    return min + static_cast<int>(static_cast<double>(max - min) * u * u);
}

/** A seed for a material's vertex shader: a float from 1 to 2, its own for each material. */
inline uint32_t seedFor(int material) {
    return 0x3F800000u | ((static_cast<uint32_t>(material) * 2u + 1u) & 0x7FFFFFu);
}

/** A seed for a material's fragment shader in [variant], its own for each material and variant. */
inline uint32_t seedFor(int material, int variant) {
    return 0x3F800000u | ((static_cast<uint32_t>(material) * 4u + static_cast<uint32_t>(variant) + 2u) & 0x7FFFFFu);
}

} // namespace render
