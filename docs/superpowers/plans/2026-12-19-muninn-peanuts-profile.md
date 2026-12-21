# Peanuts Native Profile Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The benchmark draws Sponza the way Peanuts Native draws a Switch game on each driver, for the game picked in Record, so the Thor check on Sonic X Shadow Generations can show whether Turnip comes out ahead of stock as it does in Peanuts.

**Architecture:** The work description grows the submission switches the spec lists for Peanuts (dynamic rendering, GENERAL layouts, barriers, push descriptors, a bindless texture set, dynamic state, pipeline libraries, background compiles, prewarm, occlusion queries, timelines, a recording thread, a present thread and translated-shape shaders). A Kotlin profile in Muninn turns each driver's load-check properties, the game and Peanuts' per-game rows into one work description per visit. The native renderer stays ignorant of players: it only does what the work says and fails a visit that asks for something the driver lacks.

**Tech Stack:** Kotlin, kotlinx.serialization, coroutines (`android/app`, `android/bench`, `android/bench-contract`), C++20 with Vulkan 1.3 through libadrenotools, CMake with the NDK's glslc (`android/bench/src/main/cpp`), Gradle with Kover, ktlint, detekt and clang-format.

**Spec:** `docs/superpowers/specs/2026-12-19-muninn-benchmark-design.md`: build step 3, "Peanuts and Asterwake profiles", with "Player profiles", "Peanuts Native, and Asterwake as a variation", "Per-game rules", "The scene" and "Architecture". Facts below come from Peanuts Native at `f96bf82a465bbf9f93af7d937a2ceaf6753ae175`.

## Global Constraints

- Profiles describe what Peanuts does in Muninn's own code and tables, with the Peanuts commit beside them. No code copied from Peanuts (GPL-3.0); no shaders, traces or assets from games. Only counts and sizes are taken from its game folders.
- The renderer knows nothing of players. Every switch it has is a work field, and the profile decides from the driver's properties, the game and its rows.
- A field's default keeps step 2's plain frame exactly, so a player without a profile and the existing tests are unchanged.
- `CONTRACT_VERSION` goes to 3; both apps ship together.
- Driver properties in tests are hand-written: the Thor's stock driver is driverID 8, driverVersion `0x802a4035` (512.676.53), deviceID `0x43050a01` (Adreno 740), vendorID `0x5143`, Vulkan 1.3.
- The visit process's environment takes only `TU_DEBUG`, `IR3_SHADER_DEBUG` and `FD_DEV_FEATURES`, with values of `[A-Za-z0-9_,=.:-]`, set before the driver loads.
- Results, pacing and measuring stay as step 2 built them: frames timed from SurfaceFlinger, recorded-run metrics, target frame rate from Record's setup (60 when unset) unless a game row caps it.
- No turbo. No driver binaries, game files or scene files in the repo; test fixtures are hand-written.
- minSdk 33, NDK `30.0.16248370`, CMake `3.31.6`. Translated-shape shaders compile at build time with glslc and no optimisation.
- Prose (CLAUDE.md, Debug info copy, PR text) goes through the humanizer skill. Debug info lines use the existing `DebugLine` rows and DESIGN.md's conventions (a count and its noun joined by U+00A0, numbers in mono).
- Conventional commits, signed, body lines at most 100 characters.

Left out, by ruling, with the reason recorded in the ledger at the task that meets it: Asterwake (the owner asked for Peanuts; Asterwake is a variation for a later plan); mesh draws through compute and the geometry-shader fill pass (Switch 1 games have no mesh shaders, and the scene has no geometry shaders); scaled vertex formats (the scene has none); one-lane subgroups, workgroup-memory and quad shuffles, Turnip's geometry-shader subgroups and Peanuts' 64-lane subgroup assumption (the scene's shaders use no subgroup operations and it has no geometry shaders); the Adreno 840 rows, where Fire Emblem Engage and Xenoblade Chronicles DE flush Turnip's caches after every draw (not the Thor's GPU); present gates (the scene has no host-signalled events, so a gate wait is always empty); the notes about games Qualcomm's driver crashes in or draws wrong, deferred to the Benchmark screen, which shows notes on Qualcomm results (they're prose in Peanuts' READMEs that needs reading game by game, and they change no work); the Sonic check's pass mark, which the owner runs on the Thor after this plan.

## Review Focus

- A work description whose environment names a key outside the list (`LD_PRELOAD`) or a value with a space: the visit fails naming it, and nothing is set. Pinned by `anEnvironmentKeyOutsideTheListIsAProblem` and `anEnvironmentValueWithASpaceIsAProblem` in Task 1.
- Benchmark pressed before Check drivers, with a profile picked: every visit is refused with "Check drivers first, so Muninn knows what each driver offers", and nothing launches. Pinned by `withoutACheckEveryVisitIsRefused` in Task 4.
- Record's player has no profile (Eden Duo) or none is picked: the plain frame runs and the Profile line says which. Pinned by `aPlayerWithoutAProfileRunsThePlainFrame` and `noPlayerRunsThePlainFrame` in Task 4.
- Qualcomm driver versions at the edge: 512.799 counts as old, 512.800 doesn't, and another major or driver ID never does. Pinned by `qcomOldStopsAt512800` and `qcomOldIsOnlyQualcomms512Branch` in Task 2.
- A driver below Vulkan 1.3 or without update-after-bind sampled images: Peanuts can't run on it, so its visit is refused with the reason and not drawn with a guessed path. Pinned by `aDriverBelowVulkan13IsRefused` and `aDriverWithoutUpdateAfterBindIsRefused` in Task 3.

---

### Task 1: The work description's Peanuts switches

**Files:**

- Modify: `android/bench-contract/src/main/kotlin/io/github/theprismsystem/muninn/bench/contract/Scene.kt`
- Modify: `android/bench-contract/src/main/kotlin/io/github/theprismsystem/muninn/bench/contract/Contract.kt` (`CONTRACT_VERSION = 3`)
- Test: `android/bench-contract/src/test/kotlin/io/github/theprismsystem/muninn/bench/contract/SceneTest.kt`

**Interfaces:**

- Produces, in `io.github.theprismsystem.muninn.bench.contract`:
  - `@Serializable enum class RenderApi { RENDER_PASS, DYNAMIC_RENDERING }`
  - `@Serializable enum class Descriptors { MATERIAL_SETS, PUSH, SETS_PER_DRAW }`
  - `@Serializable enum class VertexInput { BAKED, DYNAMIC }`
  - `@Serializable enum class Sync { FENCE, TIMELINE, TIMELINE_PROBED }`
  - `@Serializable enum class ShaderShape { PLAIN, TRANSLATED }`
  - `WorkDescription` gains, after its existing fields, with these defaults and ranges:

    | Field                          | Default         | Range or rule                                                                        |
    | ------------------------------ | --------------- | ------------------------------------------------------------------------------------ |
    | `renderApi`                    | `RENDER_PASS`   | `DYNAMIC_RENDERING` needs `generalLayouts`                                           |
    | `generalLayouts`               | `false`         | every attachment loaded (cleared on its first use in a frame) and stored, in GENERAL |
    | `postPasses`                   | 0               | 0 to 128: quarter-resolution full-screen passes after bloom                          |
    | `barriersPerFrame`             | 0               | 0 to 1024 full memory barriers                                                       |
    | `descriptors`                  | `MATERIAL_SETS` |                                                                                      |
    | `descriptorLock`               | `false`         |                                                                                      |
    | `bindlessTextureSlots`         | 0               | 0 (off) or 64 to 1,048,576                                                           |
    | `dynamicState`                 | `false`         |                                                                                      |
    | `dynamicStateFilter`           | `true`          |                                                                                      |
    | `vertexInput`                  | `BAKED`         | `DYNAMIC` needs `dynamicState`                                                       |
    | `vertexLayouts`                | 1               | 1 to 8                                                                               |
    | `resetDepthStencilPerPass`     | `false`         | needs `dynamicState`                                                                 |
    | `depthPrepass`                 | `false`         |                                                                                      |
    | `depthOnlyBlend`               | `false`         |                                                                                      |
    | `pipelineLibraries`            | `false`         |                                                                                      |
    | `backgroundCompileThreads`     | 0               | 0 to 4                                                                               |
    | `compileSlots`                 | 4               | 1 to 8                                                                               |
    | `prewarmThreads`               | 0               | 0 to 8                                                                               |
    | `occlusionQueriesPerFrame`     | 0               | 0 to 4096                                                                            |
    | `sync`                         | `FENCE`         |                                                                                      |
    | `recordingThread`              | `false`         |                                                                                      |
    | `presentCopy`                  | `false`         |                                                                                      |
    | `presentWaitsWithHostTimeline` | `true`          |                                                                                      |
    | `shaderShape`                  | `PLAIN`         |                                                                                      |
    | `shaderKilobytesMin`           | 20              | 20 to 256                                                                            |
    | `shaderKilobytesMax`           | 140             | `shaderKilobytesMin` to 256                                                          |
    | `environment`                  | `emptyMap()`    | keys `TU_DEBUG`, `IR3_SHADER_DEBUG`, `FD_DEV_FEATURES`; values `[A-Za-z0-9_,=.:-]+`  |

  - `problem()` reports, after the existing ranges: an out-of-range field as now; `"renderApi DYNAMIC_RENDERING needs generalLayouts"`; `"vertexInput DYNAMIC needs dynamicState"`; `"resetDepthStencilPerPass needs dynamicState"`; `"descriptors <PUSH or SETS_PER_DRAW> needs shaderShape TRANSLATED"` (step 2's set 0 holds a dynamic uniform buffer, which a push descriptor set can't); `"shaderShape TRANSLATED needs descriptors PUSH or SETS_PER_DRAW"`; `"shaderShape TRANSLATED needs bindlessTextureSlots"` (its textures come from the bindless set); `"bindlessTextureSlots needs shaderShape TRANSLATED"`; `"environment can't set <key>"`; `"environment's <key> has a character it can't take"`.

- [ ] **Step 1: Write the failing tests** in `SceneTest.kt`: `theDefaultWorkIsThePlainFrame` (a `WorkDescription()` has every new field at its default and `problem()` null, and `BenchJson.decodeVisit` of a step-2 visit's JSON, written by hand without the new keys, gives the same work); `eachNewRangeIsChecked` (for each ranged field, one value past each end names the field and range); `dynamicRenderingNeedsGeneralLayouts`; `dynamicVertexInputNeedsDynamicState`; `resettingDepthStencilNeedsDynamicState`; `anEnvironmentKeyOutsideTheListIsAProblem` (`LD_PRELOAD` gives `"environment can't set LD_PRELOAD"`); `anEnvironmentValueWithASpaceIsAProblem`; `aPeanutsShapedWorkRoundTrips` (every new field set away from its default survives encode and decode); `theContractIsVersion3`.
- [ ] **Step 2: Run them and watch them fail.** Run: `cd android && ./gradlew :bench-contract:testDebugUnitTest`. Expected: compile errors for the missing enums and fields.
- [ ] **Step 3: Implement** the enums, fields, checks and version in `Scene.kt` and `Contract.kt`. Keep `problem()`'s ranges as data, as now; the rule checks follow the ranges.
- [ ] **Step 4: Run the tests.** Same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(bench): describe Peanuts' way of drawing in the work description`.

### Task 2: What a driver offers, read Peanuts' way

**Files:**

- Modify: `android/bench/src/main/cpp/driver.cpp` (more features and limits in the properties JSON)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/profile/PeanutsDriver.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/profile/PeanutsDriverTest.kt`, `.../profile/ThorDrivers.kt` (hand-written properties)

**Interfaces:**

- Consumes: `DriverProperties` (contract).
- Produces, in `io.github.theprismsystem.muninn.profile`:
  - The load check adds features `graphicsPipelineLibrary`, `vertexInputDynamicState`, `descriptorBindingSampledImageUpdateAfterBind`, `runtimeDescriptorArray`, `descriptorBindingPartiallyBound` `shaderSampledImageArrayDynamicIndexing`, and the limits `maxDescriptorSetUpdateAfterBindSampledImages` and `maxPerStageDescriptorUpdateAfterBindSampledImages` (0 when the driver is below 1.2). `graphicsPipelineLibraryFastLinking` and `maxPushDescriptors` are there already.
  - `const val QUALCOMM = 8`, `const val TURNIP = 18`, `const val ADRENO_740 = 0x43050a01`
  - `fun qcomOld(driverId: Int, driverVersion: Long): Boolean`: driverID 8, version major (bits 22 up) 512, minor (bits 12 to 21) below 800.
  - `data class PeanutsDriver(val qualcomm: Boolean, val turnip: Boolean, val qcomOld: Boolean, val gpu: Int, val version: Long, val vulkan13: Boolean, val libraries: Boolean, val vertexInputDynamic: Boolean, val pushDescriptors: Int, val bindlessSlots: Long)` with `fun peanutsDriver(p: DriverProperties): PeanutsDriver`: `libraries` needs the extension `VK_EXT_graphics_pipeline_library`, the feature and fast linking 1; `vertexInputDynamic` needs `VK_EXT_vertex_input_dynamic_state` and its feature; `bindlessSlots` is the size Peanuts gives its texture set (`vka_tex.c` `bindless_init_once`): `min(1_048_576, head(min(set limit, per-stage limit)))`, where `head(l)` is `l - 320` when `l > 640`, else `l / 2` (5 stages of 64 bindings kept for set 0), when `descriptorBindingSampledImageUpdateAfterBind`, `runtimeDescriptorArray`, `descriptorBindingPartiallyBound` and `shaderSampledImageArrayDynamicIndexing` are all on, else 0; `vulkan13` reads `apiVersion`'s major and minor.
  - Test fixtures in `ThorDrivers.kt`: `thorStock` (as Global Constraints, with `VK_KHR_push_descriptor` at 32 push descriptors, update-after-bind on with 1,048,576 slots, no pipeline libraries, vertex input dynamic state offered), `thorTurnip` (driverID 18, Mesa 25.3.0 as `25 shl 22 or 3 shl 12`, the 740, libraries with fast linking, vertex input dynamic state, 32 push descriptors, 1,048,576 slots), `qualcomm840Package` (driverID 8, 512.840.0, the 740), and `old11Driver` (Vulkan 1.1).

- [ ] **Step 1: Write the failing tests:** `qcomOldStopsAt512800` (512.676.53 and 512.799.0 old; 512.800.0 and 512.840.0 not); `qcomOldIsOnlyQualcomms512Branch` (driverID 18 with the same version, and major 513, aren't old); `librariesNeedTheFeatureAndFastLinking` (each of extension, feature and fast linking missing turns it off); `vertexInputNeedsTheExtensionAndFeature`; `bindlessNeedsAllThreeFeatures`; `theThorsDriversReadAsPeanutsReadsThem` (stock: qualcomm, old, no libraries; Turnip: turnip, libraries, dynamic vertex input).
- [ ] **Step 2: Watch them fail.** Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*PeanutsDriverTest'`. Expected: compile errors.
- [ ] **Step 3: Implement** `PeanutsDriver.kt`, and in `driver.cpp` chain `VkPhysicalDeviceGraphicsPipelineLibraryFeaturesEXT`, `VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT` and the 1.2 features' descriptor indexing members into the existing features query, each only when its extension or version is there, plus `VkPhysicalDeviceDescriptorIndexingProperties` for the limit.
- [ ] **Step 4: Run the tests and build.** `./gradlew :app:testDebugUnitTest --tests '*PeanutsDriverTest' :bench:assembleDebug`. Expected: PASS, build succeeds.
- [ ] **Step 5: Commit** `feat(android): read each driver's properties the way Peanuts Native does`.

### Task 3: The Peanuts profile and its per-game rows

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/profile/Profile.kt`, `.../profile/PeanutsProfile.kt`, `.../profile/PeanutsGames.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/profile/PeanutsProfileTest.kt`, `.../profile/PeanutsGamesTest.kt`

**Interfaces:**

- Consumes: Task 1's fields, Task 2's `PeanutsDriver`.
- Produces:
  - `sealed interface ProfileWork { data class Runs(val work: WorkDescription) : ProfileWork; data class Refused(val reason: String) : ProfileWork }`
  - `interface Profile { val player: String; val name: String; val playerVersion: String; val writtenFor: String; val checked: Boolean; fun work(driver: DriverProperties, stock: DriverProperties, game: String?, targetFps: Int): ProfileWork; fun notes(game: String?, driver: DriverProperties): List<String> }`
  - `object Profiles { fun forPlayer(player: String?): Profile? }`: `"peanuts-native"` gives `PeanutsProfile`, anything else null.
  - `object PeanutsProfile : Profile` with `player = "peanuts-native"`, `name = "Peanuts Native"`, `playerVersion = "0.2.0"` (the release the catalog's `writtenFor` names), `writtenFor = "f96bf82"`, `checked = false` (the spec's check against recorded sessions comes after the owner's Thor run).
  - `PeanutsGames.kt`: `enum class GameEffect { BACKGROUND_PIPELINES_OFF, PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM, NO_OCCLUSION, NO_PREAMBLE, CAP_30, PRESENT_NO_HOST_WAIT, SUGGESTS_TURNIP }`, `data class DriverMatch(val driverId: Int? = null, val gpu: Int? = null, val gpuMask: Int = -1, val version: Long? = null, val qcomOld: Boolean? = null)` with `fun matches(d: PeanutsDriver): Boolean`, `data class GameRow(val catalogId: String, val titleId: String, val match: DriverMatch, val effects: Set<GameEffect>, val note: String? = null)` and `val PEANUTS_GAMES: List<GameRow>`.
- Work for a driver (`Runs`), from `WorkDescription()` with: `width` 1920, `height` 1080 (Peanuts draws Docked by default, up to 1080p); `targetFps` as given, or 30 with `CAP_30`; `trianglesPerDraw` 96 (about 2,700 geometry draws from Sponza's 262,241 triangles, 5,500 with the prepass); `geometryPasses` 10 and `postPasses` 79 (100 passes a frame with the shadow, lighting, particles, 7 bloom and final passes); `barriersPerFrame` 265; `pipelines` 240, `basePipelines` 120; `uniformBytesPerDraw` 2560 (one 2.5 KB driver block written fresh per draw; Peanuts memoises the others); `submitsPerFrame` 6; `renderApi` `DYNAMIC_RENDERING`, `generalLayouts` true; `descriptors` `PUSH` when `pushDescriptors >= 4` and not (`qcomOld` and `PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM`), else `SETS_PER_DRAW`; `descriptorLock` = `qcomOld`; `bindlessTextureSlots` = `bindlessSlots`; `dynamicState` true, `dynamicStateFilter` = not `qcomOld`; `vertexInput` `DYNAMIC` when `vertexInputDynamic` and not `qcomOld`, else `BAKED`; `vertexLayouts` 3; `resetDepthStencilPerPass` true (`vka_draw.c` forgets the depth and stencil state at every pass begin on every driver, `DM_VK_DS_PASS` defaulting to 1); `depthPrepass` true, `depthOnlyBlend` = `qcomOld`; `pipelineLibraries` = `libraries`; `backgroundCompileThreads` 2, or 0 with `BACKGROUND_PIPELINES_OFF` (the launcher's Background pipelines, on by default, two threads); `compileSlots` 1 on Turnip, else 4; `prewarmThreads` 0 when `qcomOld`, else 4; `occlusionQueriesPerFrame` 300, or 0 with `NO_OCCLUSION`; `sync` `TIMELINE_PROBED`; `recordingThread` true; `presentCopy` true; `presentWaitsWithHostTimeline` false with `PRESENT_NO_HOST_WAIT`, else true; `shaderShape` `TRANSLATED`, 20 to 140 KB; `environment`: `IR3_SHADER_DEBUG=nopreamble` with `NO_PREAMBLE`, and on Turnip on the Adreno 740 `FD_DEV_FEATURES=enable_tp_ubwc_flag_hint=` 1 when the stock driver's minor version is 700 or more, else 0 (Peanuts' `ubwc_hint`).
- `Refused("Peanuts Native needs Vulkan 1.3")` when not `vulkan13`; `Refused("Peanuts Native needs update-after-bind textures")` when `bindlessSlots < 64`.
- A row applies when its game is the one given and its match holds for the visit's driver. The rows, from each game's `game.tsv` at `f96bf82`:
  - `CAP_30`, the Adreno 740, any driver: DOOM Eternal (`doom-eternal`, `0100B1A00D8CE000`). `NO_OCCLUSION` and `NO_PREAMBLE`, Turnip on the 740: the same game.
  - `BACKGROUND_PIPELINES_OFF`, any driver: Master Detective Archives: RAIN CODE (`master-detective-archives-rain-code`, `0100149019460000`), Outer Wilds (`outer-wilds`, `01003DC0144B6000`), No More Heroes 3 (`no-more-heroes-3`, `01007C600EB42000`), Europa (`europa`, `0100C8E01DD16000`), TRIANGLE STRATEGY (`triangle-strategy`, `0100CC80140F8000`).
  - `PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM`: Tales of Eternia Remastered (`tales-of-eternia-remastered`, `010006E0230AC000`), Red Dead Redemption (`red-dead-redemption`, `01007820196A6000`).
  - `PRESENT_NO_HOST_WAIT`, Turnip version `0x06802063` on an Adreno 650 (`gpu` `0x06050000`, mask `0xffffff00`): Trails in the Sky 2nd Chapter (`trails-in-the-sky-2nd-chapter`, `01007A2027548000`).
  - `SUGGESTS_TURNIP` with note "Peanuts suggests Turnip for this game whenever Qualcomm's driver is in use": Metroid Prime Remastered (`metroid-prime-remastered`, `010012101468C000`), Mario & Luigi: Brothership (`mario-and-luigi-brothership`, `01006D0017F7A000`), THE HOUSE OF THE DEAD 2: Remake (`the-house-of-the-dead-2-remake`, `01007A3024D10000`), Devil May Cry 3 Special Edition (`devil-may-cry-3-special-edition`, `01007B600D5BC000`), BALL x PIT (`ball-x-pit`, `010086A022444000`), THE HOUSE OF THE DEAD: Remake (`the-house-of-the-dead-remake`, `010088401495E000`), Dispatch (`dispatch`, `01008BA02525A000`), Good Job! (`good-job`, `0100B0500FE4E000`), K-Pop Rising - Dream to Shine (`k-pop-rising-dream-to-shine`, `0100C9302832C000`), NBA 2K26 (`nba-2k26`, `0100CBF022E18000`), TRIANGLE STRATEGY (`triangle-strategy`, `0100CC80140F8000`), Crash Bandicoot N. Sane Trilogy (`crash-bandicoot-n-sane-trilogy`, `0100D1B006744000`). Sea of Stars (`sea-of-stars`, `01008C0016544000`) with "... whenever Qualcomm's driver before 512.800 is in use"; Pokémon Legends: Z-A (`pokemon-legends-z-a`, `0100F43008C44000`) with "... with Qualcomm's driver 512.676.53 on the Adreno 740".
  - `notes(game, driver)` lists the notes of the game's rows whose match holds for the driver, each once, so a suggestion shows on Qualcomm results only.

- [ ] **Step 1: Write the failing tests.** `PeanutsProfileTest`: `onTheThorsStockDriverPeanutsTakesItsOldQualcommPaths` (stock gives baked vertex input, the filter off, the lock, depth-only blend, per-pass depth-stencil resets, no prewarm, 4 compile slots, push descriptors, no libraries); `onTurnipPeanutsLinksLibrariesAndCompilesOneAtATime` (Turnip: dynamic vertex input, libraries, 1 slot, 4 prewarm threads, the UBWC hint 0 because stock is 512.676); `aNewerStockDriverGetsTheUbwcHint` (stock 512.762 gives hint 1); `aQualcommPackageFrom800IsntOld`; `aDriverWithoutLibrariesGetsWholePipelines`; `aDriverWithFewPushDescriptorsUsesSetsPerDraw`; `aDriverBelowVulkan13IsRefused`; `aDriverWithoutUpdateAfterBindIsRefused`; `theFrameIsAHundredPasses` (1 + 10 + 1 + 1 + 7 + 79 + 1); `theOwnersTargetIsKeptWithoutACap`; `everyWorkHasNoProblem` (each fixture's `Runs` work gives `problem() == null`). `PeanutsGamesTest`: `doomCapsEveryDriverOnThe740ButOnlyTurnipLosesQueriesAndPreambles`; `fiveGamesTurnBackgroundPipelinesOff`; `pushDescriptorsGoOnlyOnOldQualcomm` (Tales of Eternia on stock: sets per draw; on the 840 package: push); `trailsSkipsThePresentWaitOnlyOnThatTurnipOnA650`; `suggestionsAreNotesNotWork` (a `SUGGESTS_TURNIP` game's work equals a game without rows; its note is listed); `pokemonsNoteNamesTheDriver`; `everyRowNamesACatalogGame` (each `catalogId` is in `catalog/games/switch.json`, read from the repo root as the catalog tests do); `aGameWithoutRowsGetsTheDefaults` (Sonic X Shadow Generations, `sonic-x-shadow-generations`).
- [ ] **Step 2: Watch them fail.** Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*profile*'`. Expected: compile errors.
- [ ] **Step 3: Implement** `Profile.kt`, `PeanutsProfile.kt` and `PeanutsGames.kt`. Each row and rule carries a comment naming the Peanuts file it was read from (`vka_auto.h`, `vka_dev.c`, `vka_pso.c`, `vka_draw.c`, `vka_present.c`, `vka_driver.c`, `GameActivity.java`, `dm/games/<title id>/game.tsv`).
- [ ] **Step 4: Run the tests.** Same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): describe how Peanuts Native draws on each driver and game`.

### Task 4: Plan each visit from the profile, in Debug info

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/BenchmarkRun.kt` (`benchmarkVisits`, `PlannedVisit`, refusals)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/WorkOverride.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/BenchmarkLines.kt`, `.../recording/BenchmarkService.kt`, `.../MainActivity.kt`, `.../ui/screens/DebugScreen.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/benchmark/BenchmarkRunTest.kt`, `.../benchmark/WorkOverrideTest.kt`, `.../app/DebugReportTest.kt`

**Interfaces:**

- Consumes: Task 3's `Profiles`, `Profile`, `ProfileWork`.
- Produces:
  - `data class BenchmarkPlan(val profile: Profile?, val playerName: String?, val game: String?, val gameTitle: String?, val targetFps: Int)`; `fun benchmarkPlan(setup: Setup, catalog: Catalog?): BenchmarkPlan` (the setup's player's profile and catalog name, its game and catalog title, its target rounded, 60 when unset).
  - `@Serializable data class PlannedVisit(val label: String, val visit: SceneVisit?, val refusal: String?, val notes: List<String> = emptyList())`, the notes being the profile's for that driver.
  - `fun benchmarkVisits(report: BenchReport?, plan: BenchmarkPlan = BenchmarkPlan(), override: String? = null): List<PlannedVisit>` (`BenchmarkPlan()` is no profile at 60 fps; `override` is the file's text, read with `readWorkOverride`, so a file that isn't an object refuses every visit with `"bench-work.json: <message>"`): stock, each package that loads, stock again, as now. Without a profile each gets `WorkDescription(targetFps = plan.targetFps)`. With one, each driver's properties come from its `CheckOutcome.Loads` (stock is the entry with id `STOCK_ID`); `Runs` gives a visit, `Refused` a refusal. With a profile and no stock properties, every line is refused with "Check drivers first, so Muninn knows what each driver offers". `override`'s keys replace the work's before the visit is made; an override that doesn't decode, or whose work has a problem, refuses the visit with that problem.
  - `fun readWorkOverride(text: String?): JsonObject?` in `WorkOverride.kt`: null for null or blank text, the object otherwise; text that isn't an object is a `WorkOverrideError(message)`. Debug builds read `bench-work.json` from Muninn's external files directory (`/sdcard/Android/data/io.github.theprismsystem.muninn.debug/files/`) when Benchmark is pressed; release builds never do.
  - `BenchmarkRun.run(visits: List<PlannedVisit>, workOverride: Boolean = false)`: a refused visit's line is `VisitOutcome.Failed(refusal)` at once, and the run goes on. `VisitLine` gains `notes`, and `BenchmarkState` gains `workOverride`.
  - `benchmarkLines(state, canDrawOverApps, plan: BenchmarkPlan = BenchmarkPlan())`: after "Scene", a "Profile" line: `"Peanuts Native, written from f96bf82"`, `"None for <playerName>, so the plain frame"` or `"No player picked in Record, so the plain frame"`; with a profile, a "Game" line with `gameTitle` or "None picked"; after each visit's line, one "Note" line per note of its driver; "Work override" `"bench-work.json"` when the run's `workOverride` is set. The Profile line ends ", not checked yet" while the profile isn't checked.
  - `BenchTools.startBenchmark` takes the plan, which Debug info builds from Record's setup for its lines; `MainActivity` reads the override file and starts `BenchmarkService` with the planned visits.
- [ ] **Step 1: Write the failing tests.** `BenchmarkRunTest`: `eachDriverGetsItsOwnWork` (a report with stock and a Turnip package gives the profile's work for each from its own properties); `withoutACheckEveryVisitIsRefused`; `aPlayerWithoutAProfileRunsThePlainFrame`; `noPlayerRunsThePlainFrame`; `aRefusedVisitFailsAndTheRunGoesOn`; `theOverrideReplacesOnlyItsKeys`; `anOverrideWithAProblemRefusesTheVisit`. `WorkOverrideTest`: `noTextIsNoOverride`, `anObjectIsTheOverride`, `anArrayIsAnError`. `DebugReportTest`: `theProfileAndGameShowAboveTheVisits`, `aGamesNotesShow`, `anOverrideIsNamed`.
- [ ] **Step 2: Watch them fail.** Run: `cd android && ./gradlew :app:testDebugUnitTest`. Expected: compile errors.
- [ ] **Step 3: Implement.** `BenchmarkService` decodes `List<PlannedVisit>` from its extra. The lines' copy goes through the humanizer skill before it lands.
- [ ] **Step 4: Run the tests and the Android lint step.** `./gradlew :app:testDebugUnitTest` then `scripts/check-android.sh lint` from the repo root. Expected: PASS, exit 0.
- [ ] **Step 5: Commit** `feat(android): benchmark with the profile of the player picked in Record`.

### Task 5: Hand the new work to the renderer

**Files:**

- Modify: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/visit/NativeScene.kt`, `.../visit/VisitActivity.kt`
- Modify: `android/bench/src/main/cpp/renderer_state.h` (`Work`), `renderer_jni.cpp`
- Create: `android/bench/src/main/cpp/device.cpp` (instance and device creation moved out of `renderer.cpp`)
- Test: `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/visit/NativeSceneTest.kt`, `.../visit/SceneWithTest.kt`

**Interfaces:**

- Produces:
  - `packScene`'s ints: the 10 work ints as now, then, in this order: `renderApi`, `generalLayouts`, `postPasses`, `barriersPerFrame`, `descriptors`, `descriptorLock`, `bindlessTextureSlots`, `dynamicState`, `dynamicStateFilter`, `vertexInput`, `vertexLayouts`, `resetDepthStencilPerPass`, `depthPrepass`, `depthOnlyBlend`, `pipelineLibraries`, `backgroundCompileThreads`, `compileSlots`, `prewarmThreads`, `basePipelines`, `occlusionQueriesPerFrame`, `sync`, `recordingThread`, `presentCopy`, `presentWaitsWithHostTimeline`, `shaderShape`, `shaderKilobytesMin`, `shaderKilobytesMax`. Enums as ordinals, booleans as 0 or 1. `render::Work` gains the same members in the same order.
  - `fun environmentFor(work: WorkDescription): List<Pair<String, String>>` in `VisitActivity.kt`, sorted by key; the activity sets each with `Os.setenv(key, value, true)` before the renderer loads the driver.
  - `device.cpp`: `createDevice` enables exactly what the work needs: Vulkan 1.3's `dynamicRendering`, `synchronization2` and `timelineSemaphore` when used; `VK_KHR_push_descriptor` for `PUSH`; the three descriptor indexing features and `shaderSampledImageArrayDynamicIndexing` for bindless; `VK_EXT_vertex_input_dynamic_state` for `DYNAMIC`; `VK_EXT_graphics_pipeline_library` and `VK_KHR_pipeline_library` for libraries. A missing one throws `Failure{"the driver doesn't offer <name>"}` before anything is drawn, and so does `bindlessTextureSlots` above the smaller of the driver's set and per-stage update-after-bind limits.
- [ ] **Step 1: Write the failing tests:** `NativeSceneTest.theNewWorkFieldsFollowTheOldOnes` (a work with distinct values packs them after the first ten, in order); `SceneWithTest.theEnvironmentIsSortedAndComplete`.
- [ ] **Step 2: Watch them fail.** Run: `cd android && ./gradlew :bench:testDebugUnitTest`. Expected: assertion failures or compile errors.
- [ ] **Step 3: Implement** the packing, `environmentFor`, `render::Work`'s reader in `renderer_jni.cpp`, and `device.cpp`.
- [ ] **Step 4: Run the tests and build.** `./gradlew :bench:testDebugUnitTest :bench:assembleDebug`. Expected: PASS, build succeeds.
- [ ] **Step 5: Check the plain frame on the emulator** (`muninn-thor`, `ANDROID_SERIAL=emulator-5600`, validation on, the local-only upload and signal waits raised as in step 2 and never committed): Check drivers, then Benchmark with no player picked. Expected: both stock visits measure, zero validation warnings or errors. Then read the stock line's properties in Debug info and note in the ledger which Peanuts paths the emulator's driver offers.
- [ ] **Step 6: Commit** `feat(bench): take Peanuts' switches and environment into each visit`.

### Task 6: Dynamic rendering, GENERAL layouts, barriers and post passes

**Files:**

- Create: `android/bench/src/main/cpp/pass_target.h`, `pass_target.cpp`, `frame_plan.h` (header-only, host-testable)
- Modify: `renderer.cpp`, `frame_passes.cpp`, `renderer_state.h`, `CMakeLists.txt`, `shaders/` (`post.frag`)

**Interfaces:**

- Produces:
  - `struct PassTarget` (colour views and formats, an optional depth view, extent, and for `RENDER_PASS` its render pass and framebuffer) with `void beginPass(Renderer::State&, VkCommandBuffer, const PassTarget&, bool clear)` and `void endPass(Renderer::State&, VkCommandBuffer, const PassTarget&)`. `DYNAMIC_RENDERING` uses `vkCmdBeginRendering`; with `generalLayouts` every attachment is `LOAD` (or `CLEAR` on its first pass of the frame) and `STORE` in `VK_IMAGE_LAYOUT_GENERAL`, and every image the renderer makes moves to GENERAL once, at creation. Without `presentCopy` the final pass draws into the swapchain image, which moves from UNDEFINED to GENERAL after its acquire and to PRESENT_SRC_KHR before its present.
  - Pipelines take `VkPipelineRenderingCreateInfo` instead of a render pass under `DYNAMIC_RENDERING`.
  - `frame_plan.h`: `std::vector<int> barriersAtBoundaries(int passes, int barriers, bool oneAtEach)`: how many full memory barriers go before each pass, the first included (that one orders this frame's writes after the frame before's reads, as step 2's external subpass dependencies did), summing to `max(barriers, oneAtEach ? passes : 0)`, spread as evenly as integers allow, earlier boundaries taking the remainder. Under `DYNAMIC_RENDERING` `oneAtEach` is true, since those barriers are also what orders one pass's writes before the next one's reads. A barrier is `vkCmdPipelineBarrier2` with one `VkMemoryBarrier2`, all commands to all commands, memory read and write both ways.
  - `postPasses` quarter-resolution `R16G16B16A16_SFLOAT` passes after bloom, ping-ponging two images, each sampling the last; tone mapping adds the last one at a weight of 1/64, so the work can't be dropped. `passCount()` becomes `1 + geometryPasses + 1 + 1 + 7 + postPasses + 1`.
- [ ] **Step 1: Write the failing host test** `frame_plan_test.cpp` in the scratchpad (the project has no C++ test runner, as in step 2): `barriersAtBoundaries(100, 265, true)` sums to 265 over 100 boundaries, each 2 or 3; `(12, 0, true)` gives twelve 1s; `(12, 0, false)` gives twelve 0s; `(3, 5, false)` gives `{2, 2, 1}`. Compile with the host clang against `frame_plan.h` and watch it fail (no header yet).
- [ ] **Step 2: Implement** `frame_plan.h`, then run the host test. Expected: "fails 0".
- [ ] **Step 3: Implement** `PassTarget`, the dynamic-rendering pipelines, GENERAL layouts, barriers and post passes, keeping `RENDER_PASS` with default layouts exactly as step 2 drew it. Compile `post.frag` with the other shaders.
- [ ] **Step 4: Build and run on the emulator**, once plain and once with `bench-work.json` `{"renderApi":"DYNAMIC_RENDERING","generalLayouts":true,"postPasses":79,"barriersPerFrame":265,"geometryPasses":10}`. Expected: both measure, zero validation warnings or errors, and a screenshot of each pass shows the lit scene.
- [ ] **Step 5: Commit** `feat(bench): draw passes with dynamic rendering in GENERAL layouts`.

### Task 7: Shaders in a translator's shape

**Files:**

- Create: `android/bench/src/main/shaders/translated.vert`, `translated.frag`, `translated_depth.frag`, `android/bench/src/main/cpp/shaders.h`, `shaders.cpp`
- Modify: `CMakeLists.txt`

**Interfaces:**

- Produces:
  - Templates in Ryujinx's output shape: constants read from a storage buffer (`set 0, binding 1`, `vec4 c[]`), a support uniform buffer (`binding 0`: render scale, alpha reference), the per-draw block (`binding 2`, `uniformBytesPerDraw` bytes as `vec4 d[160]` with the model matrix first) and the frame uniforms (`binding 3`); textures from the bindless set (`set 1`, `texture2D t[]` plus one sampler) at the index in the draw block; full precision, no relaxed precision; specialisation constant 0 a `bool` depth convention on the vertex shader, which declares `invariant gl_Position`, 1 a `uint` alpha function (0 to 7, never to always) on the fragment shaders. Each template's body is `BLOCKS` copies of a block of register arithmetic over `c[]` with indices that depend on earlier results, written out by CMake's `string(REPEAT)`, and one multiply by the seed constant `1.2345678` (`0x3F9E0652`).
  - CMake compiles each template at `BLOCKS` values chosen so the SPIR-V is about 20, 30, 45, 65, 90, 115 and 140 KB, with `--target-env=vulkan1.1` and no `-O`, into `.inc` arrays. The task records the measured sizes in the ledger.
  - `shaders.h`: `const std::vector<uint32_t>& translatedModule(Stage stage, int kilobytes)` (the nearest size at or above, else the largest); `std::vector<uint32_t> withSeed(const std::vector<uint32_t>& spirv, uint32_t seedBits)` replaces the literal of the one `OpConstant` whose value is `0x3F9E0652`, and throws `Failure` when there isn't exactly one; `int moduleKilobytes(int pipeline, int min, int max)`: `min + (max - min) * u * u` with `u` a hash of the pipeline index in [0, 1), so most shaders are small and a few large, as Peanuts' compile notes say.
- [ ] **Step 1: Write the failing host test** `shaders_test.cpp` in the scratchpad over a hand-written 12-word SPIR-V fragment holding one `OpConstant` of `0x3F9E0652`: `withSeed` changes that word only and keeps the length; a module with two such constants, or none, throws; `moduleKilobytes` stays inside [20, 140] for pipelines 0 to 999 and has its median below 60.
- [ ] **Step 2: Implement** `shaders.cpp` and run the host test. Expected: "fails 0".
- [ ] **Step 3: Write the templates and the CMake generation**, build, and list each `.inc`'s byte size. Expected: within 10% of the targets above; adjust `BLOCKS` until they are.
- [ ] **Step 4: Commit** `feat(bench): generate shaders shaped like a shader translator's`.

### Task 8: Pipelines: libraries, background compiles, prewarm and skipped draws

**Files:**

- Create: `android/bench/src/main/cpp/pipeline_bank.h`, `pipeline_bank.cpp`
- Modify: `renderer.cpp`, `renderer_state.h`, `CMakeLists.txt`

**Interfaces:**

- Consumes: Task 6's rendering formats, Task 7's modules.
- Produces:
  - `struct PipelineKey { uint16_t material; uint8_t layout; uint8_t variant; }` (variant 0 the G-buffer, 1 the depth prepass); `layout` is always 0 when `vertexInput` is `DYNAMIC`, since the layout is then state, not part of the pipeline.
  - `class PipelineBank` with `VkPipeline get(const PipelineKey&)`, `void prewarm(const std::vector<PipelineKey>&)`, `int built() const` and a destructor that stops and joins its threads. `get` returns a ready pipeline, the optimised one once it exists. On a miss with `backgroundCompileThreads` 0 it builds on the calling thread and returns it (the draw waits); with background threads it queues the build and returns `VK_NULL_HANDLE`, and the draw is skipped until the pipeline is ready.
  - Building: with `pipelineLibraries`, a material's stage libraries (vertex input interface per layout, pre-rasterisation, fragment shader, fragment output interface per variant), are made without `RETAIN_LINK_TIME_OPTIMIZATION_INFO` (Peanuts adds it only once its probe adopts it). A key whose libraries all exist is fast-linked on the asking thread, as `vka_pso.c` links on the frame's path; only missing libraries are built in the background, or on the asking thread with no background threads. Each fast-linked pipeline is then queued for one optimiser thread named `vk-psopt`, at nice 10, which builds a whole pipeline from the same shaders, holds back while any draw's pipeline is queued, and swaps the result into the bank (`vka_pso.c` `opt_main`). A replaced pipeline stays alive until the bank is destroyed, since recorded frames may still use it. Without libraries, a whole pipeline.
  - A gate admits at most `compileSlots` compiles at once, frame builds before speculative ones (prewarm and optimised pipelines). `prewarmThreads` threads take the prewarm queue; the renderer prewarms every key of materials `[0, basePipelines)` at construction, so a driver with prewarm compiles the base set during the warm-up and one without builds it on first need.
  - Under `TRANSLATED`, material `m`'s vertex module is `withSeed(translatedModule(VERTEX, moduleKilobytes(m, min, max)), seedFor(m))` for both variants, so the prepass and the G-buffer draw it orders compute the same depth, and its fragment module is `withSeed(translatedModule(stage, moduleKilobytes(m, min, max)), seedFor(m, variant))`, so every pipeline's fragment shader differs; specialisation constant 0 is true for even materials, and 1 is always (7) for even materials and greater-or-equal (6) against an alpha reference of 0 for odd ones, so every fragment passes.
- [ ] **Step 1: Build** with the bank in place of `createMaterialPipeline`, all four paths reachable from the work.
- [ ] **Step 2: Run on the emulator** with `bench-work.json` `{"backgroundCompileThreads":2,"compileSlots":1,"prewarmThreads":4,"pipelines":48,"basePipelines":24}` (fewer than the profile's 240, since SwiftShader compiles slowly), and again with `"backgroundCompileThreads":0`, and with `"pipelineLibraries":true` if the emulator's driver offers them (Task 5's ledger note; otherwise the Thor's Turnip run checks that path). These runs use the plain shaders; translated ones need Task 9's descriptors and run there. Expected: each measures with zero validation warnings or errors; the first pass's pipelines-built count is 48 (times the layouts when baked).
- [ ] **Step 3: Commit** `feat(bench): build pipelines from libraries and in the background, as Peanuts does`.

### Task 9: Draw recording: dynamic state, vertex input, descriptors and queries

**Files:**

- Create: `android/bench/src/main/cpp/state_filter.h` (header-only, host-testable), `draw_recorder.h`, `draw_recorder.cpp`
- Modify: `renderer.cpp`, `renderer_state.h`, `frame_plan.h`

**Interfaces:**

- Consumes: Task 8's `PipelineBank::get`, Task 7's binding layout.
- Produces:
  - `state_filter.h`: `struct DrawState` (cull mode, front face, topology, depth test, depth write, depth compare op, depth bounds test, stencil test, stencil op, depth bias enable, rasterizer discard, primitive restart, vertex layout) and `class StateFilter { uint32_t changes(const DrawState&); void forgetDepthStencil(); void forgetAll(); }`: the bit mask of fields to set; with the filter off every field's bit is set on every draw.
  - Per draw in a geometry pass: bind the pipeline when it changed; under `dynamicState`, the 1.3 core `vkCmdSet*` calls for the fields the filter says; under `DYNAMIC` vertex input, `vkCmdSetVertexInputEXT` for the draw's layout (draw `i` uses layout `hash(i) % vertexLayouts`, a hash of the draw's index alone, so every material draws with every layout and `BAKED` builds a pipeline per material and layout; each layout presents the same interleaved buffer with its attributes declared in a different order); under `resetDepthStencilPerPass`, the seven depth and stencil states set at each pass start and `forgetDepthStencil()`. `forgetAll()` runs at each command buffer's start and after binding any pipeline without the dynamic state (lighting, particles, bloom, post and final), since that leaves the dynamic state undefined.
  - Descriptors: `MATERIAL_SETS` as step 2; `PUSH` pushes set 0's four bindings at each pass start and then, per draw, only the draw block binding (Peanuts' partial pushes on Qualcomm and Turnip); `SETS_PER_DRAW` allocates a set from the slot's pool, writes the four bindings and binds it, per draw, the pool reset when the slot comes round. `descriptorLock` takes one process-wide mutex around each push or update. Bindless: one update-after-bind set of `bindlessTextureSlots` with the scene's textures in the first slots, partially bound, written once.
  - Each draw writes `uniformBytesPerDraw` fresh bytes (its model matrix, texture index and the rest) into the slot's per-draw memory.
  - Depth prepass: before a geometry pass's G-buffer draws, the same draws with variant 1, depth test less-or-equal and depth write on; the G-buffer draws then test equal with depth write off. Under `depthOnlyBlend` the prepass pipelines write all colour channels through blend ZERO, ONE; otherwise their colour write mask is 0.
  - Queries: `frame_plan.h`'s `std::vector<int> queriedDraws(int draws, int queries)`: `min(draws, queries)` draw indices spread evenly from 0; those draws run inside `vkCmdBeginQuery`/`vkCmdEndQuery` on the slot's occlusion pool, reset at the frame's start outside any pass, and the slot reads the results with no wait flag when it comes round, ignoring `VK_NOT_READY`.
- [ ] **Step 1: Write the failing host tests** `state_filter_test.cpp` and an addition to `frame_plan_test.cpp` in the scratchpad: the filter sets everything on the first draw, nothing on an identical second, only the changed field after one change, everything every draw when off, the seven depth-stencil fields after `forgetDepthStencil()`, and everything after `forgetAll()`; `queriedDraws(5500, 300)` is 300 distinct indices from 0 in steps of 18 or 19, `queriedDraws(10, 300)` all ten, `queriedDraws(100, 0)` none. Watch them fail.
- [ ] **Step 2: Implement** `state_filter.h` and `queriedDraws`, and run the host tests. Expected: "fails 0".
- [ ] **Step 3: Implement** `DrawRecorder` and wire it into the geometry passes.
- [ ] **Step 4: Run on the emulator** with the full stock-shaped override (`TRANSLATED` shaders, `dynamicState`, filter off, `BAKED` with 3 layouts, resets, prepass with depth-only blend, `SETS_PER_DRAW` and the lock, bindless, 300 queries), then the Turnip-shaped one (`TRANSLATED` shaders, bindless, filter on, `DYNAMIC` vertex input if offered, `PUSH`, no depth-only blend). Expected: each measures, zero validation warnings or errors, screenshots show the lit scene.
- [ ] **Step 5: Commit** `feat(bench): record draws with Peanuts' state, descriptors and queries`.

### Task 10: Submission: timelines, a recording thread and a present thread

**Files:**

- Create: `android/bench/src/main/cpp/submission.h`, `submission.cpp`
- Modify: `renderer.cpp`, `renderer_state.h`

**Interfaces:**

- Produces:
  - Sync: `FENCE` as step 2. `TIMELINE`: one timeline semaphore every submit signals with the next value; a slot remembers its last value and `vkWaitSemaphores` for it before reuse. `TIMELINE_PROBED`: at construction the renderer submits a command buffer that waits for an event the host sets 20 ms later and times a zero-timeout `vkGetFenceStatus` on its fence; 10 ms or more means the driver waits for the GPU there (`vka_dev.c` `tl_zero_query_waits`) (Turnip on KGSL before Mesa `e984ef29`), and then each submit gets a fence and a host thread waits for those fences in order and signals the timeline values with `vkSignalSemaphore`. Otherwise it's `TIMELINE`. The choice is logged under `MuninnBench`. Every submit, from any thread, goes through one queue lock that also hands out the next timeline value, so values reach the queue in order; with the host-signalled timeline, the present copy's value goes through the same fence ring as the frame's, so the host signals every value.
  - `recordingThread`: a worker thread runs each segment's recording and submit in order while the frame thread writes the next segment's per-draw data and asks the bank for its pipelines; `frame` returns once the last segment is queued, and a slot's reuse waits for its recording to finish as well as its GPU work.
  - `presentCopy`: the final pass draws into the slot's own `R8G8B8A8_UNORM` output image, and a present thread, per frame in order: when `presentWaitsWithHostTimeline` or the timeline isn't host-signalled, waits on the CPU for the frame's last value (or fence); acquires a swapchain image; records a barrier from colour-attachment writes to transfer reads on the output image (with the CPU wait, no semaphore orders them) and a blit of the output into it (the swapchain made with transfer-destination use, layouts undefined to transfer destination to present source); submits it, waiting for the acquire on the GPU and signalling the image's semaphore and the next timeline value (or a fence); and presents. A slot's reuse waits for its copy too. `kWaitNs` timeouts stay, with failures named as now.
  - GPU time stays the union of the frame's own segments' timestamps; the copy isn't counted.
- [ ] **Step 1: Implement** the three, leaving `FENCE` with no threads exactly as step 2 drew it.
- [ ] **Step 2: Run on the emulator** with `{"sync":"TIMELINE"}`, `{"sync":"TIMELINE_PROBED"}`, `{"recordingThread":true}` and `{"presentCopy":true}` one at a time, then all together. Expected: each measures, zero validation warnings or errors, the probe's choice in the log, and Home mid-pass still stops the run.
- [ ] **Step 3: Commit** `feat(bench): submit on a timeline from a recording thread and present from a thread`.

### Task 11: The whole Peanuts frame on the emulator, and the docs

**Files:**

- Modify: `CLAUDE.md`

- [ ] **Step 1: Run the profile on the emulator** with no override: pick Peanuts Native and Sonic X Shadow Generations in Record, Check drivers, then Benchmark. Expected: both stock visits measure with the Peanuts work, zero validation warnings or errors, Debug info shows the Profile and Game lines, and a screenshot shows the lit scene.
- [ ] **Step 2: Write CLAUDE.md's update** through the humanizer skill: the Peanuts profile and where its rules come from, the per-game rows, the Profile, Game and Note lines, `bench-work.json` for debug builds, and the new renderer files.
- [ ] **Step 3: Run every check.** `scripts/check-base.sh all` and `scripts/check-android.sh all`, logs to the scratchpad. Expected: exit 0 each.
- [ ] **Step 4: Commit** `docs: describe the Peanuts Native profile`.

After the plan: the owner checks it on the Thor. Check drivers, pick Peanuts Native and Sonic X Shadow Generations in Record, then Benchmark. The spec's mark: Turnip T31 well ahead of stock, as the recorded session had it (+21% average fps, 1% low about doubled, stutters a quarter of stock's). The scene's weight (draws, passes, resolution) may then be tuned once against the recorded stock run.
