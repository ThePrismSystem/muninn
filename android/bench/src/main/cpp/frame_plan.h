// How a frame's fixed amounts of work spread over its passes and draws. Header only, with no
// Vulkan, so a host compiler can test it.
#pragma once

#include <algorithm>
#include <vector>

namespace render {

/**
 * How many full memory barriers go before each of [passes] passes, the first included: that one
 * orders this frame's writes after the frame before's reads. They sum to [barriers], or to one at
 * each pass when [oneAtEach] asks for more, spread as evenly as whole numbers allow, the earlier
 * passes taking what's left over.
 */
inline std::vector<int> barriersAtBoundaries(int passes, int barriers, bool oneAtEach) {
    if (passes <= 0)
        return {};
    int total = std::max(barriers, oneAtEach ? passes : 0);
    std::vector<int> out(static_cast<size_t>(passes), total / passes);
    for (int i = 0; i < total % passes; ++i)
        out[static_cast<size_t>(i)] += 1;
    return out;
}

/**
 * The draws that run inside an occlusion query: min(draws, queries) of them, spread evenly from
 * the first.
 */
inline std::vector<int> queriedDraws(int draws, int queries) {
    int count = std::min(draws, queries);
    std::vector<int> out;
    for (int i = 0; i < count; ++i)
        out.push_back(static_cast<int>(static_cast<long long>(i) * draws / count));
    return out;
}

} // namespace render
