// The frame around the G-buffer: a shadow map before it, then lighting, particles, bloom, tone
// mapping and a HUD. These pipelines are built when the renderer is, so they never count as
// pipelines built during a pass.
#include <algorithm>
#include <cmath>
#include <limits>

#include "renderer_state.h"

using namespace render;

namespace {

const uint32_t kDepthVert[] =
#include "depth.vert.inc"
    ;
const uint32_t kLightingFrag[] =
#include "lighting.frag.inc"
    ;
const uint32_t kParticlesVert[] =
#include "particles.vert.inc"
    ;
const uint32_t kParticlesFrag[] =
#include "particles.frag.inc"
    ;
const uint32_t kBloomDownFrag[] =
#include "bloom_down.frag.inc"
    ;
const uint32_t kBloomUpFrag[] =
#include "bloom_up.frag.inc"
    ;
const uint32_t kTonemapFrag[] =
#include "tonemap.frag.inc"
    ;
const uint32_t kUiVert[] =
#include "ui.vert.inc"
    ;
const uint32_t kUiFrag[] =
#include "ui.frag.inc"
    ;
const uint32_t kPostFrag[] =
#include "post.frag.inc"
    ;

constexpr uint32_t kParticles = 4096;
constexpr uint32_t kHudRectangles = 32;
constexpr float kBloomThreshold = 1.0f;
constexpr float kBloomStrength = 0.3f;
constexpr uint32_t kPushBytes = 16;
// How much of the post chain's last image tone mapping adds, enough that it can't be left out.
constexpr float kPostWeight = 1.0f / 64.0f;

constexpr VkPipelineStageFlags kAttachmentStages = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                                                   VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT |
                                                   VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
constexpr VkAccessFlags kAttachmentWrites =
    VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
constexpr VkAccessFlags kReads =
    VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_SHADER_READ_BIT;

/**
 * The same two dependencies for every pass after the G-buffer: wait for the passes before to
 * finish reading and writing this pass's targets, and make this pass's writes visible to the
 * passes that read them. The frame's passes share their targets across frames in flight, so
 * the waits reach back into the previous frame too.
 */
std::array<VkSubpassDependency, 2> dependencies() {
    std::array<VkSubpassDependency, 2> out{};
    out[0].srcSubpass = VK_SUBPASS_EXTERNAL;
    out[0].dstSubpass = 0;
    out[0].srcStageMask = kAttachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    out[0].srcAccessMask = kAttachmentWrites;
    out[0].dstStageMask = kAttachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    out[0].dstAccessMask = kAttachmentWrites | kReads;
    out[1].srcSubpass = 0;
    out[1].dstSubpass = VK_SUBPASS_EXTERNAL;
    out[1].srcStageMask = kAttachmentStages;
    out[1].srcAccessMask = kAttachmentWrites;
    out[1].dstStageMask = kAttachmentStages | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
    out[1].dstAccessMask = kReads;
    return out;
}

/** An orthographic view down [light] that holds the whole of the bounds. */
Mat4 lightMatrix(const Vec3 &light, const Vec3 &low, const Vec3 &high) {
    Vec3 center = (low + high) * 0.5f;
    float radius = (high - low).length() * 0.5f;
    Vec3 up = std::fabs(light.y) > 0.9f ? Vec3{0.0f, 0.0f, 1.0f} : Vec3{0.0f, 1.0f, 0.0f};
    Mat4 view = lookAt(center - light * radius, center, up);
    constexpr float kHuge = std::numeric_limits<float>::max();
    Vec3 lowest{kHuge, kHuge, kHuge};
    Vec3 highest{-kHuge, -kHuge, -kHuge};
    for (int corner = 0; corner < 8; ++corner) {
        Vec3 p =
            view.point({(corner & 1) ? high.x : low.x, (corner & 2) ? high.y : low.y, (corner & 4) ? high.z : low.z});
        lowest = {std::min(lowest.x, p.x), std::min(lowest.y, p.y), std::min(lowest.z, p.z)};
        highest = {std::max(highest.x, p.x), std::max(highest.y, p.y), std::max(highest.z, p.z)};
    }
    // The view looks down -z, so the nearest corner has the largest z.
    return orthographic(lowest.x, highest.x, lowest.y, highest.y, -highest.z, -lowest.z) * view;
}

/** Moves a swapchain image between the layout it's presented in and GENERAL, for dynamic rendering. */
void swapchainLayout(const Vk &vk, VkCommandBuffer commands, VkImage image, VkImageLayout from, VkImageLayout to) {
    bool drawing = to == VK_IMAGE_LAYOUT_GENERAL;
    VkImageMemoryBarrier barrier{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    barrier.srcQueueFamilyIndex = barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier.image = image;
    barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    barrier.oldLayout = from;
    barrier.newLayout = to;
    barrier.srcAccessMask = drawing ? 0 : VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
    barrier.dstAccessMask = drawing ? VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT : 0;
    vk.vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
                            drawing ? VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT
                                    : VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT,
                            0, 0, nullptr, 0, nullptr, 1, &barrier);
}

void setViewport(const Vk &vk, VkCommandBuffer commands, uint32_t width, uint32_t height) {
    VkViewport view{0.0f, 0.0f, static_cast<float>(width), static_cast<float>(height), 0.0f, 1.0f};
    VkRect2D area{{0, 0}, {width, height}};
    vk.vkCmdSetViewport(commands, 0, 1, &view);
    vk.vkCmdSetScissor(commands, 0, 1, &area);
}

} // namespace

void Renderer::State::createFrameTargets() {
    auto width = static_cast<uint32_t>(work.width);
    auto height = static_cast<uint32_t>(work.height);
    VkImageUsageFlags color = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
    shadowMap = createImage(kShadowSize, kShadowSize, 1, kDepthFormat,
                            VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT,
                            VK_IMAGE_ASPECT_DEPTH_BIT);
    hdr = createImage(width, height, 1, kHdrFormat, color, VK_IMAGE_ASPECT_COLOR_BIT);
    // Half size, then a quarter, an eighth and a sixteenth.
    for (int level = 0; level < kBloomLevels; ++level)
        bloom[level] = createImage(std::max(width >> (level + 1), 1u), std::max(height >> (level + 1), 1u), 1,
                                   kHdrFormat, color, VK_IMAGE_ASPECT_COLOR_BIT);
    if (work.postPasses > 0)
        for (Image &image : post)
            image = createImage(std::max(width / 4, 1u), std::max(height / 4, 1u), 1, kHdrFormat, color,
                                VK_IMAGE_ASPECT_COLOR_BIT);
    // In the swapchain's format, so the copy into it changes nothing.
    if (work.presentCopy != 0)
        for (int slot = 0; slot < work.framesInFlight; ++slot)
            outputs.push_back(createImage(swapExtent.width, swapExtent.height, 1, swapFormat,
                                          VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT,
                                          VK_IMAGE_ASPECT_COLOR_BIT));

    lightViewProjection = lightMatrix(light, boundsMin, boundsMax);
    for (const auto &transform : transforms)
        shadowMatrices.push_back(lightViewProjection * Mat4::from(transform.data()));
}

void Renderer::State::createFramePasses() {
    auto passDependencies = dependencies();
    constexpr VkImageLayout readOnlyDepth = VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL;
    constexpr VkImageLayout drawing = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
    constexpr VkImageLayout reading = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    constexpr VkImageLayout undefined = VK_IMAGE_LAYOUT_UNDEFINED;
    constexpr VkAttachmentLoadOp clear = VK_ATTACHMENT_LOAD_OP_CLEAR;
    constexpr VkAttachmentLoadOp load = VK_ATTACHMENT_LOAD_OP_LOAD;
    constexpr VkAttachmentLoadOp discard = VK_ATTACHMENT_LOAD_OP_DONT_CARE;

    shadowPass = createRenderPass({attachment(kDepthFormat, clear, undefined, readOnlyDepth)},
                                  VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, passDependencies);
    shadowFramebuffer = createFramebuffer(shadowPass, {shadowMap.view}, kShadowSize, kShadowSize);

    // Lighting covers every pixel; the particles then add to it, testing against the G-buffer's
    // depth without writing it.
    lightingPass = createRenderPass({attachment(kHdrFormat, discard, undefined, drawing)}, undefined, passDependencies);
    lightingFramebuffer = createFramebuffer(lightingPass, {hdr.view}, hdr.width, hdr.height);
    particlePass = createRenderPass(
        {attachment(kHdrFormat, load, drawing, reading), attachment(kDepthFormat, load, readOnlyDepth, readOnlyDepth)},
        readOnlyDepth, passDependencies);
    particleFramebuffer = createFramebuffer(particlePass, {hdr.view, depth.view}, hdr.width, hdr.height);

    // Going down, each level is drawn afresh; coming back up, each adds onto what's there.
    bloomDownPass =
        createRenderPass({attachment(kHdrFormat, discard, undefined, reading)}, undefined, passDependencies);
    bloomUpPass = createRenderPass({attachment(kHdrFormat, load, reading, reading)}, undefined, passDependencies);
    for (int level = 0; level < kBloomLevels; ++level)
        bloomFramebuffers[level] =
            createFramebuffer(bloomDownPass, {bloom[level].view}, bloom[level].width, bloom[level].height);

    finalPass = createRenderPass({attachment(swapFormat, discard, undefined, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR)},
                                 undefined, passDependencies);
    for (VkImageView view : swapViews)
        swapFramebuffers.push_back(createFramebuffer(finalPass, {view}, swapExtent.width, swapExtent.height));
    if (outputs.empty())
        return;
    // Compatible with the final pass, so its pipelines draw here too; left ready for the copy.
    outputPass = createRenderPass({attachment(swapFormat, discard, undefined, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)},
                                  undefined, passDependencies);
    for (const Image &output : outputs)
        outputFramebuffers.push_back(createFramebuffer(outputPass, {output.view}, output.width, output.height));
}

void Renderer::State::createFrameDescriptors() {
    auto sampled = [](uint32_t binding) {
        return VkDescriptorSetLayoutBinding{binding, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1,
                                            VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
    };
    lightingLayout = setLayout({sampled(0),
                                sampled(1),
                                sampled(2),
                                sampled(3),
                                {4, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr}});
    particleLayout = setLayout({{0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 1, VK_SHADER_STAGE_VERTEX_BIT, nullptr}});
    imageLayout = setLayout({sampled(0)});
    finalLayout = setLayout({sampled(0), sampled(1), sampled(2)});

    VkImageLayout colorRead = readLayout(false);
    VkImageLayout depthRead = readLayout(true);
    for (Slot &slot : slots) {
        slot.lightingSet = allocateSet(lightingLayout);
        writeImage(slot.lightingSet, 0, albedo.view, nearestSampler, colorRead);
        writeImage(slot.lightingSet, 1, normals.view, nearestSampler, colorRead);
        writeImage(slot.lightingSet, 2, depth.view, nearestSampler, depthRead);
        writeImage(slot.lightingSet, 3, shadowMap.view, shadowSampler, depthRead);
        writeBuffer(slot.lightingSet, 4, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, slot.frameUniforms.buffer, 0,
                    kFrameUniformBytes);
        slot.particleSet = allocateSet(particleLayout);
        writeBuffer(slot.particleSet, 0, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, slot.frameUniforms.buffer, 0,
                    kFrameUniformBytes);
    }

    // What each bloom pass reads: the lit frame, then each level going down, then each level
    // coming back up from the smallest.
    std::vector<VkImageView> sources = {hdr.view};
    for (int level = 0; level + 1 < kBloomLevels; ++level)
        sources.push_back(bloom[level].view);
    for (int level = kBloomLevels - 1; level > 0; --level)
        sources.push_back(bloom[level].view);
    for (VkImageView view : sources) {
        VkDescriptorSet set = allocateSet(imageLayout);
        writeImage(set, 0, view, clampSampler, colorRead);
        bloomSets.push_back(set);
    }
    // What the post chain reads: the bloom, then each of its own two images.
    if (work.postPasses > 0)
        for (VkImageView view : {bloom[0].view, post[0].view, post[1].view}) {
            VkDescriptorSet set = allocateSet(imageLayout);
            writeImage(set, 0, view, clampSampler, colorRead);
            postSets.push_back(set);
        }
    finalSet = allocateSet(finalLayout);
    writeImage(finalSet, 0, hdr.view, clampSampler, colorRead);
    writeImage(finalSet, 1, bloom[0].view, clampSampler, colorRead);
    // The post chain's last image; without one, the bloom stands in and tone mapping skips it.
    VkImageView lastPost =
        work.postPasses > 0 ? post[static_cast<size_t>((work.postPasses - 1) % 2)].view : bloom[0].view;
    writeImage(finalSet, 2, lastPost, clampSampler, colorRead);
}

void Renderer::State::createFramePipelines() {
    VkShaderModule depthVert = shader(kDepthVert, sizeof kDepthVert);
    VkShaderModule lightingFrag = shader(kLightingFrag, sizeof kLightingFrag);
    VkShaderModule particlesVert = shader(kParticlesVert, sizeof kParticlesVert);
    VkShaderModule particlesFrag = shader(kParticlesFrag, sizeof kParticlesFrag);
    VkShaderModule bloomDownFrag = shader(kBloomDownFrag, sizeof kBloomDownFrag);
    VkShaderModule bloomUpFrag = shader(kBloomUpFrag, sizeof kBloomUpFrag);
    VkShaderModule tonemapFrag = shader(kTonemapFrag, sizeof kTonemapFrag);
    VkShaderModule uiVert = shader(kUiVert, sizeof kUiVert);
    VkShaderModule uiFrag = shader(kUiFrag, sizeof kUiFrag);

    shadowLayout = pipelineLayout({}, VK_SHADER_STAGE_VERTEX_BIT, sizeof(Mat4::m));
    lightingPipelineLayout = pipelineLayout({lightingLayout}, 0, 0);
    particlePipelineLayout = pipelineLayout({particleLayout}, 0, 0);
    bloomLayout = pipelineLayout({imageLayout}, VK_SHADER_STAGE_FRAGMENT_BIT, kPushBytes);
    finalPipelineLayout = pipelineLayout({finalLayout}, VK_SHADER_STAGE_FRAGMENT_BIT, kPushBytes);
    uiLayout = pipelineLayout({}, 0, 0);

    // The shadow map needs only positions.
    VkVertexInputBindingDescription binding{0, static_cast<uint32_t>(kVertexBytes), VK_VERTEX_INPUT_RATE_VERTEX};
    VkVertexInputAttributeDescription position{0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0};
    VkPipelineVertexInputStateCreateInfo positions{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    positions.vertexBindingDescriptionCount = 1;
    positions.pVertexBindingDescriptions = &binding;
    positions.vertexAttributeDescriptionCount = 1;
    positions.pVertexAttributeDescriptions = &position;
    PipelineSpec spec;
    spec.vertex = depthVert;
    spec.input = &positions;
    spec.colorAttachments = 0;
    spec.depthTest = true;
    spec.depthWrite = true;
    spec.depthBias = true;
    spec.layout = shadowLayout;
    spec.renderPass = shadowPass;
    spec.depthFormat = kDepthFormat;
    shadowPipeline = graphicsPipeline(spec);

    auto fullscreen = [&](VkShaderModule fragment, Blend blend, VkPipelineLayout layout, VkRenderPass pass,
                          VkFormat format, const VkSpecializationInfo *specialization = nullptr) {
        PipelineSpec full;
        full.vertex = fullscreenVert;
        full.fragment = fragment;
        full.specialization = specialization;
        full.blend = blend;
        full.layout = layout;
        full.renderPass = pass;
        full.colorFormats = {format};
        return graphicsPipeline(full);
    };
    lightingPipeline = fullscreen(lightingFrag, Blend::None, lightingPipelineLayout, lightingPass, kHdrFormat);
    bloomDownPipeline = fullscreen(bloomDownFrag, Blend::None, bloomLayout, bloomDownPass, kHdrFormat);
    bloomUpPipeline = fullscreen(bloomUpFrag, Blend::Additive, bloomLayout, bloomUpPass, kHdrFormat);
    // Tone mapping reads the post chain only when there is one.
    VkSpecializationMapEntry postEntry{0, 0, sizeof(VkBool32)};
    VkBool32 withPost = work.postPasses > 0 ? VK_TRUE : VK_FALSE;
    VkSpecializationInfo postSpecialization{1, &postEntry, sizeof withPost, &withPost};
    tonemapPipeline =
        fullscreen(tonemapFrag, Blend::None, finalPipelineLayout, finalPass, swapFormat, &postSpecialization);
    if (work.postPasses > 0)
        postPipeline =
            fullscreen(shader(kPostFrag, sizeof kPostFrag), Blend::None, bloomLayout, VK_NULL_HANDLE, kHdrFormat);

    spec = PipelineSpec{};
    spec.vertex = particlesVert;
    spec.fragment = particlesFrag;
    spec.blend = Blend::Additive;
    spec.depthTest = true;
    spec.layout = particlePipelineLayout;
    spec.renderPass = particlePass;
    spec.colorFormats = {kHdrFormat};
    spec.depthFormat = kDepthFormat;
    particlePipeline = graphicsPipeline(spec);

    spec = PipelineSpec{};
    spec.vertex = uiVert;
    spec.fragment = uiFrag;
    spec.blend = Blend::Alpha;
    spec.layout = uiLayout;
    spec.renderPass = finalPass;
    spec.colorFormats = {swapFormat};
    uiPipeline = graphicsPipeline(spec);
}

void Renderer::State::recordShadow(VkCommandBuffer commands) {
    VkClearValue clear{};
    clear.depthStencil = {1.0f, 0};
    PassTarget target;
    target.renderPass = shadowPass;
    target.framebuffer = shadowFramebuffer;
    target.extent = {kShadowSize, kShadowSize};
    target.clears = {clear};
    target.depth = {shadowMap.view, true, clear};
    beginPass(commands, target);
    setViewport(vk, commands, kShadowSize, kShadowSize);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, shadowPipeline);
    VkDeviceSize zero = 0;
    vk.vkCmdBindVertexBuffers(commands, 0, 1, &vertices.buffer, &zero);
    vk.vkCmdBindIndexBuffer(commands, indices.buffer, 0, VK_INDEX_TYPE_UINT32);
    for (size_t mesh = 0; mesh < meshRanges.size(); ++mesh) {
        const MeshRange &range = meshRanges[mesh];
        if (range.indexCount == 0)
            continue;
        vk.vkCmdPushConstants(commands, shadowLayout, VK_SHADER_STAGE_VERTEX_BIT, 0, sizeof(Mat4::m),
                              shadowMatrices[mesh].m);
        vk.vkCmdDrawIndexed(commands, range.indexCount, 1, range.firstIndex, range.vertexOffset, 0);
    }
    endPass(commands);
}

void Renderer::State::recordLighting(VkCommandBuffer commands) {
    Slot &slot = slots[recordingSlot];
    PassTarget target;
    target.renderPass = lightingPass;
    target.framebuffer = lightingFramebuffer;
    target.extent = {hdr.width, hdr.height};
    target.colors = {{hdr.view, true, {}}};
    beginPass(commands, target);
    setViewport(vk, commands, hdr.width, hdr.height);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, lightingPipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, lightingPipelineLayout, 0, 1,
                               &slot.lightingSet, 0, nullptr);
    vk.vkCmdDraw(commands, 3, 1, 0, 0);
    endPass(commands);
}

void Renderer::State::recordParticles(VkCommandBuffer commands) {
    Slot &slot = slots[recordingSlot];
    PassTarget target;
    target.renderPass = particlePass;
    target.framebuffer = particleFramebuffer;
    target.extent = {hdr.width, hdr.height};
    target.colors = {{hdr.view, false, {}}};
    target.depth = {depth.view, false, {}};
    beginPass(commands, target);
    setViewport(vk, commands, hdr.width, hdr.height);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, particlePipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, particlePipelineLayout, 0, 1,
                               &slot.particleSet, 0, nullptr);
    vk.vkCmdDraw(commands, 6, kParticles, 0, 0);
    endPass(commands);
}

void Renderer::State::recordBloom(VkCommandBuffer commands, int pass) {
    // Passes 0 to 3 draw levels 0 to 3 going down; passes 4 to 6 draw levels 2 to 0 coming up.
    bool down = pass < kBloomLevels;
    int level = down ? pass : 2 * kBloomLevels - 2 - pass;
    const Image &source = down ? (pass == 0 ? hdr : bloom[pass - 1]) : bloom[level + 1];
    const Image &target = bloom[level];
    PassTarget pass2;
    pass2.renderPass = down ? bloomDownPass : bloomUpPass;
    pass2.framebuffer = bloomFramebuffers[level];
    pass2.extent = {target.width, target.height};
    pass2.colors = {{target.view, down, {}}};
    beginPass(commands, pass2);
    setViewport(vk, commands, target.width, target.height);
    VkPipelineLayout layout = bloomLayout;
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, down ? bloomDownPipeline : bloomUpPipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, 1,
                               &bloomSets[static_cast<size_t>(pass)], 0, nullptr);
    // One texel of the source, and the bright-pass threshold on the first pass only.
    float constants[4] = {1.0f / static_cast<float>(source.width), 1.0f / static_cast<float>(source.height),
                          pass == 0 ? kBloomThreshold : 0.0f, 0.0f};
    vk.vkCmdPushConstants(commands, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof constants, constants);
    vk.vkCmdDraw(commands, 3, 1, 0, 0);
    endPass(commands);
}

void Renderer::State::recordPost(VkCommandBuffer commands, int pass) {
    // Each pass reads the one before, the first the bloom, and the two images take turns.
    const Image &target = post[static_cast<size_t>(pass % 2)];
    const Image &source = pass == 0 ? bloom[0] : post[static_cast<size_t>((pass + 1) % 2)];
    VkDescriptorSet set = postSets[pass == 0 ? 0 : static_cast<size_t>(1 + (pass + 1) % 2)];
    PassTarget postTarget;
    postTarget.extent = {target.width, target.height};
    postTarget.colors = {{target.view, pass < 2, {}}};
    beginPass(commands, postTarget);
    setViewport(vk, commands, target.width, target.height);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, postPipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, bloomLayout, 0, 1, &set, 0, nullptr);
    float constants[4] = {1.0f / static_cast<float>(source.width), 1.0f / static_cast<float>(source.height), 0.0f,
                          0.0f};
    vk.vkCmdPushConstants(commands, bloomLayout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof constants, constants);
    vk.vkCmdDraw(commands, 3, 1, 0, 0);
    endPass(commands);
}

void Renderer::State::recordFinal(VkCommandBuffer commands) {
    bool copied = !outputs.empty();
    uint32_t image = copied ? 0 : slots[recordingSlot].image;
    PassTarget target;
    target.extent = swapExtent;
    if (copied) {
        target.renderPass = outputPass;
        target.framebuffer = dynamic() ? VK_NULL_HANDLE : outputFramebuffers[recordingSlot];
        target.colors = {{outputs[recordingSlot].view, true, {}}};
    } else {
        target.renderPass = finalPass;
        target.framebuffer = dynamic() ? VK_NULL_HANDLE : swapFramebuffers[image];
        target.colors = {{swapViews[image], true, {}}};
    }
    if (dynamic() && !copied)
        swapchainLayout(vk, commands, swapImages[image], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_GENERAL);
    beginPass(commands, target);
    setViewport(vk, commands, swapExtent.width, swapExtent.height);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, tonemapPipeline);
    vk.vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, finalPipelineLayout, 0, 1, &finalSet, 0,
                               nullptr);
    float constants[4] = {encodeGamma ? 1.0f : 0.0f, kBloomStrength, work.postPasses > 0 ? kPostWeight : 0.0f, 0.0f};
    vk.vkCmdPushConstants(commands, finalPipelineLayout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof constants, constants);
    vk.vkCmdDraw(commands, 3, 1, 0, 0);
    vk.vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, uiPipeline);
    vk.vkCmdDraw(commands, 6, kHudRectangles, 0, 0);
    endPass(commands);
    if (dynamic() && !copied)
        swapchainLayout(vk, commands, swapImages[image], VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
}
