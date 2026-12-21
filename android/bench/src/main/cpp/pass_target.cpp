// Beginning and ending a pass, with a classic render pass or with dynamic rendering. Dynamic
// rendering keeps every image the frame draws in the GENERAL layout, as Peanuts Native does, and
// orders one pass after another with full memory barriers in place of subpass dependencies.

#include <vector>

#include "renderer_state.h"

using namespace render;

namespace {

constexpr uint64_t kWaitNs = 10'000'000'000ULL;

VkRenderingAttachmentInfo attachmentInfo(const TargetImage &image) {
    VkRenderingAttachmentInfo info{VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO};
    info.imageView = image.view;
    info.imageLayout = VK_IMAGE_LAYOUT_GENERAL;
    info.loadOp = image.clear ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;
    info.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    info.clearValue = image.clearValue;
    return info;
}

} // namespace

VkImageLayout Renderer::State::readLayout(bool depthImage) const {
    if (dynamic())
        return VK_IMAGE_LAYOUT_GENERAL;
    return depthImage ? VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL : VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
}

void Renderer::State::beginPass(VkCommandBuffer commands, const PassTarget &target) {
    if (!dynamic()) {
        VkRenderPassBeginInfo begin{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        begin.renderPass = target.renderPass;
        begin.framebuffer = target.framebuffer;
        begin.renderArea.extent = target.extent;
        begin.clearValueCount = static_cast<uint32_t>(target.clears.size());
        begin.pClearValues = target.clears.empty() ? nullptr : target.clears.data();
        vk.vkCmdBeginRenderPass(commands, &begin, VK_SUBPASS_CONTENTS_INLINE);
        return;
    }
    std::vector<VkRenderingAttachmentInfo> colors;
    for (const TargetImage &color : target.colors)
        colors.push_back(attachmentInfo(color));
    VkRenderingAttachmentInfo depthInfo = attachmentInfo(target.depth);
    VkRenderingInfo info{VK_STRUCTURE_TYPE_RENDERING_INFO};
    info.renderArea.extent = target.extent;
    info.layerCount = 1;
    info.colorAttachmentCount = static_cast<uint32_t>(colors.size());
    info.pColorAttachments = colors.empty() ? nullptr : colors.data();
    info.pDepthAttachment = target.depth.view != VK_NULL_HANDLE ? &depthInfo : nullptr;
    vk.vkCmdBeginRendering(commands, &info);
}

void Renderer::State::endPass(VkCommandBuffer commands) {
    if (dynamic())
        vk.vkCmdEndRendering(commands);
    else
        vk.vkCmdEndRenderPass(commands);
}

void Renderer::State::fullBarriers(VkCommandBuffer commands, int count) {
    VkMemoryBarrier2 barrier{VK_STRUCTURE_TYPE_MEMORY_BARRIER_2};
    barrier.srcStageMask = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT;
    barrier.srcAccessMask = VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT;
    barrier.dstStageMask = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT;
    barrier.dstAccessMask = VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT;
    VkDependencyInfo dependency{VK_STRUCTURE_TYPE_DEPENDENCY_INFO};
    dependency.memoryBarrierCount = 1;
    dependency.pMemoryBarriers = &barrier;
    for (int i = 0; i < count; ++i)
        vk.vkCmdPipelineBarrier2(commands, &dependency);
}

void Renderer::State::moveTargetsToGeneral() {
    std::vector<std::pair<VkImage, VkImageAspectFlags>> images = {
        {shadowMap.image, VK_IMAGE_ASPECT_DEPTH_BIT}, {depth.image, VK_IMAGE_ASPECT_DEPTH_BIT},
        {albedo.image, VK_IMAGE_ASPECT_COLOR_BIT},    {normals.image, VK_IMAGE_ASPECT_COLOR_BIT},
        {hdr.image, VK_IMAGE_ASPECT_COLOR_BIT},
    };
    for (const Image &level : bloom)
        images.emplace_back(level.image, VK_IMAGE_ASPECT_COLOR_BIT);
    for (const Image &image : post)
        if (image.image != VK_NULL_HANDLE)
            images.emplace_back(image.image, VK_IMAGE_ASPECT_COLOR_BIT);
    for (const Image &image : outputs)
        images.emplace_back(image.image, VK_IMAGE_ASPECT_COLOR_BIT);
    std::vector<VkImageMemoryBarrier> barriers;
    for (const auto &[image, aspect] : images) {
        VkImageMemoryBarrier barrier{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = image;
        barrier.subresourceRange = {aspect, 0, 1, 0, 1};
        barrier.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        barrier.newLayout = VK_IMAGE_LAYOUT_GENERAL;
        barrier.dstAccessMask = VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT;
        barriers.push_back(barrier);
    }

    VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    poolInfo.queueFamilyIndex = family;
    VkCommandPool pool = VK_NULL_HANDLE;
    check(vk.vkCreateCommandPool(device, &poolInfo, nullptr, &pool), "vkCreateCommandPool");
    cleanup.push_back([this, pool] { vk.vkDestroyCommandPool(device, pool, nullptr); });
    VkCommandBufferAllocateInfo allocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    allocation.commandPool = pool;
    allocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    allocation.commandBufferCount = 1;
    VkCommandBuffer commands = VK_NULL_HANDLE;
    check(vk.vkAllocateCommandBuffers(device, &allocation, &commands), "vkAllocateCommandBuffers");
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    vk.vkBeginCommandBuffer(commands, &begin);
    vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0,
                            nullptr, 0, nullptr, static_cast<uint32_t>(barriers.size()), barriers.data());
    check(vk.vkEndCommandBuffer(commands), "vkEndCommandBuffer");
    VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    VkFence fence = VK_NULL_HANDLE;
    check(vk.vkCreateFence(device, &fenceInfo, nullptr, &fence), "vkCreateFence");
    cleanup.push_back([this, fence] { vk.vkDestroyFence(device, fence, nullptr); });
    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    submit.commandBufferCount = 1;
    submit.pCommandBuffers = &commands;
    check(vk.vkQueueSubmit(queue, 1, &submit, fence), "vkQueueSubmit");
    check(vk.vkWaitForFences(device, 1, &fence, VK_TRUE, kWaitNs), "vkWaitForFences");
}
