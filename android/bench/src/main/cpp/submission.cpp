#include "submission.h"

#include <pthread.h>

#include <chrono>

#include "driver.h"

namespace render {

namespace {

constexpr uint64_t kWaitNs = 10'000'000'000ULL;
// vka_dev.c's probe: the host sets the event after 20 ms, and a status query of 10 ms or more
// means the driver waited for the GPU.
constexpr auto kProbeDelay = std::chrono::milliseconds(20);
constexpr auto kProbeSlow = std::chrono::milliseconds(10);

void check(VkResult result, const char *call) {
    if (result != VK_SUCCESS)
        throw Failure{called(call, result)};
}

} // namespace

Worker::Worker(const char *name) : thread([this, label = std::string(name)] { run(label); }) {}

Worker::~Worker() {
    {
        std::lock_guard<std::mutex> held(lock);
        stopping = true;
    }
    changed.notify_all();
    thread.join();
}

uint64_t Worker::post(std::function<void()> job) {
    uint64_t ticket = 0;
    {
        std::lock_guard<std::mutex> held(lock);
        jobs.push_back(std::move(job));
        ticket = ++posted;
    }
    changed.notify_all();
    return ticket;
}

bool Worker::waitFor(uint64_t ticket, uint64_t timeoutNs) {
    std::unique_lock<std::mutex> held(lock);
    return changed.wait_for(held, std::chrono::nanoseconds(timeoutNs), [&] { return done >= ticket; });
}

std::string Worker::failure() {
    std::lock_guard<std::mutex> held(lock);
    return failed;
}

void Worker::run(std::string name) {
    pthread_setname_np(pthread_self(), name.c_str());
    for (;;) {
        std::function<void()> job;
        {
            std::unique_lock<std::mutex> held(lock);
            changed.wait(held, [&] { return stopping || !jobs.empty(); });
            if (jobs.empty())
                return;
            job = std::move(jobs.front());
            jobs.pop_front();
        }
        std::string problem;
        try {
            // After a failure the rest are skipped; the frame thread ends the visit.
            if (failure().empty())
                job();
        } catch (const Failure &failure) {
            problem = failure.reason;
        }
        {
            std::lock_guard<std::mutex> held(lock);
            if (failed.empty())
                failed = problem;
            done += 1;
        }
        changed.notify_all();
    }
}

bool fenceQueryWaits(const Vk &vk, VkDevice device, VkQueue queue, uint32_t family) {
    VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    poolInfo.queueFamilyIndex = family;
    VkCommandPool pool = VK_NULL_HANDLE;
    check(vk.vkCreateCommandPool(device, &poolInfo, nullptr, &pool), "vkCreateCommandPool");
    VkEvent event = VK_NULL_HANDLE;
    VkFence fence = VK_NULL_HANDLE;
    bool slow = false;
    try {
        VkCommandBufferAllocateInfo allocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        allocation.commandPool = pool;
        allocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocation.commandBufferCount = 1;
        VkCommandBuffer commands = VK_NULL_HANDLE;
        check(vk.vkAllocateCommandBuffers(device, &allocation, &commands), "vkAllocateCommandBuffers");
        VkEventCreateInfo eventInfo{VK_STRUCTURE_TYPE_EVENT_CREATE_INFO};
        check(vk.vkCreateEvent(device, &eventInfo, nullptr, &event), "vkCreateEvent");
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        check(vk.vkCreateFence(device, &fenceInfo, nullptr, &fence), "vkCreateFence");
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        vk.vkBeginCommandBuffer(commands, &begin);
        vk.vkCmdWaitEvents(commands, 1, &event, VK_PIPELINE_STAGE_HOST_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0,
                           nullptr, 0, nullptr, 0, nullptr);
        check(vk.vkEndCommandBuffer(commands), "vkEndCommandBuffer");
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &commands;
        check(vk.vkQueueSubmit(queue, 1, &submit, fence), "vkQueueSubmit");
        std::thread setter([&] {
            std::this_thread::sleep_for(kProbeDelay);
            vk.vkSetEvent(device, event);
        });
        auto start = std::chrono::steady_clock::now();
        vk.vkGetFenceStatus(device, fence);
        slow = std::chrono::steady_clock::now() - start >= kProbeSlow;
        setter.join();
        VkResult waited = vk.vkWaitForFences(device, 1, &fence, VK_TRUE, kWaitNs);
        if (waited == VK_TIMEOUT)
            throw Failure{"the GPU didn't finish the timeline probe within 10 seconds"};
        check(waited, "vkWaitForFences");
    } catch (...) {
        vk.vkDestroyFence(device, fence, nullptr);
        vk.vkDestroyEvent(device, event, nullptr);
        vk.vkDestroyCommandPool(device, pool, nullptr);
        throw;
    }
    vk.vkDestroyFence(device, fence, nullptr);
    vk.vkDestroyEvent(device, event, nullptr);
    vk.vkDestroyCommandPool(device, pool, nullptr);
    return slow;
}

Submission::Submission(const Vk &vk, VkDevice device, VkQueue queue, SyncMode mode)
    : vk(vk), device(device), queue(queue), syncMode(mode) {
    if (mode == SyncMode::Fence)
        return;
    VkSemaphoreTypeCreateInfo type{VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO};
    type.semaphoreType = VK_SEMAPHORE_TYPE_TIMELINE;
    VkSemaphoreCreateInfo info{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    info.pNext = &type;
    check(vk.vkCreateSemaphore(device, &info, nullptr, &timeline), "vkCreateSemaphore");
    if (mode == SyncMode::HostTimeline)
        signaller = std::thread([this] { signal(); });
}

Submission::~Submission() {
    {
        std::lock_guard<std::mutex> held(signalLock);
        stopping = true;
    }
    signalChanged.notify_all();
    if (signaller.joinable())
        signaller.join();
    for (VkFence fence : allFences)
        vk.vkDestroyFence(device, fence, nullptr);
    if (timeline != VK_NULL_HANDLE)
        vk.vkDestroySemaphore(device, timeline, nullptr);
}

VkFence Submission::takeFence() {
    std::lock_guard<std::mutex> held(signalLock);
    if (!freeFences.empty()) {
        VkFence fence = freeFences.back();
        freeFences.pop_back();
        return fence;
    }
    VkFenceCreateInfo info{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    VkFence fence = VK_NULL_HANDLE;
    check(vk.vkCreateFence(device, &info, nullptr, &fence), "vkCreateFence");
    allFences.push_back(fence);
    return fence;
}

uint64_t Submission::submit(const VkSubmitInfo &info, VkFence fence, uint64_t waitValue,
                            VkPipelineStageFlags waitStage) {
    if (syncMode == SyncMode::Fence) {
        std::lock_guard<std::mutex> held(queueLock);
        check(vk.vkQueueSubmit(queue, 1, &info, fence), "vkQueueSubmit");
        return 0;
    }
    std::vector<VkSemaphore> waits(info.pWaitSemaphores, info.pWaitSemaphores + info.waitSemaphoreCount);
    std::vector<VkPipelineStageFlags> stages(info.pWaitDstStageMask, info.pWaitDstStageMask + info.waitSemaphoreCount);
    std::vector<uint64_t> waitValues(waits.size(), 0);
    if (waitValue > 0) {
        waits.push_back(timeline);
        stages.push_back(waitStage);
        waitValues.push_back(waitValue);
    }
    std::vector<VkSemaphore> signals(info.pSignalSemaphores, info.pSignalSemaphores + info.signalSemaphoreCount);
    std::vector<uint64_t> signalValues(signals.size(), 0);
    VkFence hostFence = syncMode == SyncMode::HostTimeline ? takeFence() : VK_NULL_HANDLE;

    std::lock_guard<std::mutex> held(queueLock);
    // The lock hands out the values, so they reach the queue in order.
    uint64_t next = ++value;
    if (syncMode == SyncMode::Timeline) {
        signals.push_back(timeline);
        signalValues.push_back(next);
    }
    VkTimelineSemaphoreSubmitInfo values{VK_STRUCTURE_TYPE_TIMELINE_SEMAPHORE_SUBMIT_INFO};
    values.waitSemaphoreValueCount = static_cast<uint32_t>(waitValues.size());
    values.pWaitSemaphoreValues = waitValues.data();
    values.signalSemaphoreValueCount = static_cast<uint32_t>(signalValues.size());
    values.pSignalSemaphoreValues = signalValues.data();
    VkSubmitInfo submit = info;
    submit.pNext = &values;
    submit.waitSemaphoreCount = static_cast<uint32_t>(waits.size());
    submit.pWaitSemaphores = waits.data();
    submit.pWaitDstStageMask = stages.data();
    submit.signalSemaphoreCount = static_cast<uint32_t>(signals.size());
    submit.pSignalSemaphores = signals.data();
    check(vk.vkQueueSubmit(queue, 1, &submit, hostFence), "vkQueueSubmit");
    if (hostFence != VK_NULL_HANDLE) {
        {
            std::lock_guard<std::mutex> signalHeld(signalLock);
            pending.emplace_back(hostFence, next);
        }
        signalChanged.notify_all();
    }
    return next;
}

VkResult Submission::present(const VkPresentInfoKHR &info) {
    std::lock_guard<std::mutex> held(queueLock);
    return vk.vkQueuePresentKHR(queue, &info);
}

bool Submission::wait(uint64_t target, uint64_t timeoutNs) {
    VkSemaphoreWaitInfo info{VK_STRUCTURE_TYPE_SEMAPHORE_WAIT_INFO};
    info.semaphoreCount = 1;
    info.pSemaphores = &timeline;
    info.pValues = &target;
    VkResult waited = vk.vkWaitSemaphores(device, &info, timeoutNs);
    if (waited == VK_TIMEOUT)
        return false;
    check(waited, "vkWaitSemaphores");
    return true;
}

std::string Submission::failure() {
    std::lock_guard<std::mutex> held(signalLock);
    return failed;
}

void Submission::signal() {
    pthread_setname_np(pthread_self(), "vk-timeline");
    for (;;) {
        std::pair<VkFence, uint64_t> next;
        {
            std::unique_lock<std::mutex> held(signalLock);
            signalChanged.wait(held, [&] { return stopping || !pending.empty(); });
            if (pending.empty() || !failed.empty())
                return;
            next = pending.front();
        }
        // In order: each fence, then the value its submit stands for.
        VkResult waited = vk.vkWaitForFences(device, 1, &next.first, VK_TRUE, kWaitNs);
        std::string problem;
        if (waited == VK_TIMEOUT) {
            problem = "the GPU didn't finish a submit within 10 seconds";
        } else if (waited != VK_SUCCESS) {
            problem = called("vkWaitForFences", waited);
        } else {
            VkSemaphoreSignalInfo info{VK_STRUCTURE_TYPE_SEMAPHORE_SIGNAL_INFO};
            info.semaphore = timeline;
            info.value = next.second;
            VkResult signalled = vk.vkSignalSemaphore(device, &info);
            if (signalled != VK_SUCCESS)
                problem = called("vkSignalSemaphore", signalled);
            vk.vkResetFences(device, 1, &next.first);
        }
        std::lock_guard<std::mutex> held(signalLock);
        if (!problem.empty()) {
            failed = problem;
            return;
        }
        pending.pop_front();
        freeFences.push_back(next.first);
    }
}

} // namespace render
