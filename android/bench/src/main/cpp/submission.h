// Submitting frames as Peanuts Native does: on a fence per frame, on a timeline semaphore, or on a
// timeline the host signals itself when the driver's zero-timeout fence query waits for the GPU;
// with every submit through one queue lock, and with work threads that run jobs in order.
#pragma once

#include <condition_variable>
#include <cstdint>
#include <deque>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <utility>
#include <vector>

#include "vulkan_table.h"

namespace render {

/** One thread running posted jobs in order. A job that throws Failure is reported, not rethrown. */
class Worker {
  public:
    explicit Worker(const char *name);
    /** Runs what's queued, then stops. */
    ~Worker();
    Worker(const Worker &) = delete;
    Worker &operator=(const Worker &) = delete;

    /** Queues [job]; returns its ticket. */
    uint64_t post(std::function<void()> job);
    /** Waits until the job with [ticket] and every one before it has run; false on timeout. */
    bool waitFor(uint64_t ticket, uint64_t timeoutNs);
    /** The first failure a job threw, or empty. */
    std::string failure();

  private:
    void run(std::string name);

    std::mutex lock;
    std::condition_variable changed;
    std::deque<std::function<void()>> jobs;
    uint64_t posted = 0;
    uint64_t done = 0;
    std::string failed;
    bool stopping = false;
    std::thread thread;
};

enum class SyncMode { Fence, Timeline, HostTimeline };

/** True when vkGetFenceStatus, asked about a fence still pending, waits for the GPU (10 ms or more). */
bool fenceQueryWaits(const Vk &vk, VkDevice device, VkQueue queue, uint32_t family);

class Submission {
  public:
    Submission(const Vk &vk, VkDevice device, VkQueue queue, SyncMode mode);
    /** Stops the host's signalling once everything submitted is signalled, or a wait timed out. */
    ~Submission();
    Submission(const Submission &) = delete;
    Submission &operator=(const Submission &) = delete;

    SyncMode mode() const { return syncMode; }
    /**
     * Submits [info] under the queue lock, with [fence] in FENCE mode. On a timeline it signals the
     * next value, which it returns; the host-signalled timeline gives the submit a fence of its own
     * and signals the value when that fence does. A [waitValue] above 0 makes the GPU wait for it.
     */
    uint64_t submit(const VkSubmitInfo &info, VkFence fence, uint64_t waitValue = 0,
                    VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
    VkResult present(const VkPresentInfoKHR &info);
    /** Waits on the CPU for timeline [value]; false on timeout. */
    bool wait(uint64_t value, uint64_t timeoutNs);
    /** The signalling thread's failure, or empty. */
    std::string failure();

  private:
    VkFence takeFence();
    void signal();

    const Vk &vk;
    VkDevice device;
    VkQueue queue;
    SyncMode syncMode;
    VkSemaphore timeline = VK_NULL_HANDLE;
    std::mutex queueLock;
    uint64_t value = 0;

    std::mutex signalLock;
    std::condition_variable signalChanged;
    std::deque<std::pair<VkFence, uint64_t>> pending;
    std::vector<VkFence> freeFences, allFences;
    std::string failed;
    bool stopping = false;
    std::thread signaller;
};

} // namespace render
