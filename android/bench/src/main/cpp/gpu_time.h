// How long the GPU spent on a frame, from each submit's start and end timestamps.
#pragma once

#include <algorithm>
#include <cstdint>
#include <utility>
#include <vector>

/**
 * The ticks the GPU was busy over a frame: the union of each submit's span. A gap while a submit
 * waited to be sent counts not at all, and a submit that overlapped the one before counts the
 * overlap once. [stamps] holds each submit's start then its end; [mask] keeps the valid bits.
 */
inline uint64_t busyTicks(const std::vector<uint64_t> &stamps, uint64_t mask) {
    std::vector<std::pair<uint64_t, uint64_t>> spans;
    for (size_t i = 0; i + 1 < stamps.size(); i += 2) {
        uint64_t start = (stamps[i] - stamps[0]) & mask;
        uint64_t end = (stamps[i + 1] - stamps[0]) & mask;
        spans.emplace_back(start, std::max(start, end));
    }
    std::sort(spans.begin(), spans.end());
    uint64_t busy = 0;
    uint64_t reached = 0;
    for (const auto &[start, end] : spans) {
        uint64_t from = std::max(start, reached);
        if (end > from)
            busy += end - from;
        reached = std::max(reached, end);
    }
    return busy;
}
