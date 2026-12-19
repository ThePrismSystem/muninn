package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.Descriptors
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.RenderApi
import io.github.theprismsystem.muninn.bench.contract.ShaderShape
import io.github.theprismsystem.muninn.bench.contract.Sync
import io.github.theprismsystem.muninn.bench.contract.VertexInput
import io.github.theprismsystem.muninn.bench.contract.WorkDescription

// Peanuts Native's frame at f96bf82, sized for Sponza. The counts come from Peanuts' compile and
// frame notes for Switch games; the switches from dm/gfx/vk_android (vka_auto.h for the per-driver
// defaults, vka_dev.c for the features it needs, vka_pso.c for pipelines, vka_draw.c for state,
// descriptors and queries, vka_present.c for the present thread, vka_driver.c for Turnip's
// environment) and the launcher's GameActivity.java for Background pipelines.

private const val DOCKED_WIDTH = 1920
private const val DOCKED_HEIGHT = 1080
private const val CAPPED_FPS = 30
private const val TRIANGLES_PER_DRAW = 96
private const val GEOMETRY_PASSES = 10
private const val POST_PASSES = 79
private const val BARRIERS = 265
private const val PIPELINES = 240
private const val BASE_PIPELINES = 120
private const val DRIVER_BLOCK_BYTES = 2560
private const val SUBMITS = 6
private const val MIN_PUSH_DESCRIPTORS = 4
private const val MIN_BINDLESS_SLOTS = 64L
private const val VERTEX_LAYOUTS = 3
private const val BACKGROUND_THREADS = 2
private const val TURNIP_COMPILE_SLOTS = 1
private const val COMPILE_SLOTS = 4
private const val PREWARM_THREADS = 4
private const val OCCLUSION_QUERIES = 300
private const val SHADER_KILOBYTES_MIN = 20
private const val SHADER_KILOBYTES_MAX = 140
private const val UBWC_HINT_FROM = 700L
private const val MINOR_SHIFT = 12
private const val MINOR_MASK = 0x3ffL

object PeanutsProfile : Profile {
    override val player = "peanuts-native"
    override val name = "Peanuts Native"
    override val playerVersion = "0.2.0"
    override val writtenFor = "f96bf82"
    override val checked = false

    override fun work(
        driver: DriverProperties,
        stock: DriverProperties,
        game: String?,
        targetFps: Int,
    ): ProfileWork {
        val d = peanutsDriver(driver)
        return when {
            !d.vulkan13 -> ProfileWork.Refused("Peanuts Native needs Vulkan 1.3")
            d.bindlessSlots < MIN_BINDLESS_SLOTS ->
                ProfileWork.Refused(
                    "Peanuts Native needs update-after-bind textures",
                )
            else -> ProfileWork.Runs(frame(d, stock, gameEffects(game, d), targetFps))
        }
    }

    override fun notes(
        game: String?,
        driver: DriverProperties,
    ): List<String> {
        val d = peanutsDriver(driver)
        return PEANUTS_GAMES.filter { it.catalogId == game && it.match.matches(d) }.mapNotNull { it.note }.distinct()
    }

    private fun frame(
        d: PeanutsDriver,
        stock: DriverProperties,
        effects: Set<GameEffect>,
        targetFps: Int,
    ): WorkDescription {
        val old = d.qcomOld
        val pushOff = old && GameEffect.PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM in effects
        return WorkDescription(
            width = DOCKED_WIDTH,
            height = DOCKED_HEIGHT,
            targetFps = if (GameEffect.CAP_30 in effects) CAPPED_FPS else targetFps,
            trianglesPerDraw = TRIANGLES_PER_DRAW,
            geometryPasses = GEOMETRY_PASSES,
            pipelines = PIPELINES,
            basePipelines = BASE_PIPELINES,
            uniformBytesPerDraw = DRIVER_BLOCK_BYTES,
            submitsPerFrame = SUBMITS,
            renderApi = RenderApi.DYNAMIC_RENDERING,
            generalLayouts = true,
            postPasses = POST_PASSES,
            barriersPerFrame = BARRIERS,
            descriptors =
                if (d.pushDescriptors >= MIN_PUSH_DESCRIPTORS &&
                    !pushOff
                ) {
                    Descriptors.PUSH
                } else {
                    Descriptors.SETS_PER_DRAW
                },
            descriptorLock = old,
            bindlessTextureSlots = d.bindlessSlots.toInt(),
            dynamicState = true,
            dynamicStateFilter = !old,
            vertexInput = if (d.vertexInputDynamic && !old) VertexInput.DYNAMIC else VertexInput.BAKED,
            vertexLayouts = VERTEX_LAYOUTS,
            // vka_draw.c forgets the depth and stencil state at every pass begin, on every driver.
            resetDepthStencilPerPass = true,
            depthPrepass = true,
            depthOnlyBlend = old,
            pipelineLibraries = d.libraries,
            backgroundCompileThreads = if (GameEffect.BACKGROUND_PIPELINES_OFF in effects) 0 else BACKGROUND_THREADS,
            compileSlots = if (d.turnip) TURNIP_COMPILE_SLOTS else COMPILE_SLOTS,
            prewarmThreads = if (old) 0 else PREWARM_THREADS,
            occlusionQueriesPerFrame = if (GameEffect.NO_OCCLUSION in effects) 0 else OCCLUSION_QUERIES,
            sync = Sync.TIMELINE_PROBED,
            recordingThread = true,
            presentCopy = true,
            presentWaitsWithHostTimeline = GameEffect.PRESENT_NO_HOST_WAIT !in effects,
            shaderShape = ShaderShape.TRANSLATED,
            shaderKilobytesMin = SHADER_KILOBYTES_MIN,
            shaderKilobytesMax = SHADER_KILOBYTES_MAX,
            environment = environment(d, stock, effects),
        )
    }

    private fun environment(
        d: PeanutsDriver,
        stock: DriverProperties,
        effects: Set<GameEffect>,
    ): Map<String, String> {
        val preamble = if (GameEffect.NO_PREAMBLE in effects) mapOf("IR3_SHADER_DEBUG" to "nopreamble") else emptyMap()
        val stockMinor = (stock.driverVersion shr MINOR_SHIFT) and MINOR_MASK
        val hint =
            if (d.turnip && d.gpu == ADRENO_740) {
                mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=${if (stockMinor >= UBWC_HINT_FROM) 1 else 0}")
            } else {
                emptyMap()
            }
        return preamble + hint
    }
}
