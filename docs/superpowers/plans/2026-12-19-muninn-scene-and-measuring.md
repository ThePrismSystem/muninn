# Scene and Measuring Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Muninn Bench draws Sponza along a camera path on any driver from a plain work description, in a fresh process per visit, and Muninn measures each visit's two passes from SurfaceFlinger with the recorded-run metric code, watching the GPU's clock and heat, all run from Debug info.

**Architecture:** Muninn Bench downloads the scene once, reads it in Kotlin and hands flat buffers to a native Vulkan renderer that draws one frame per call. A Kotlin visit loop in a `:visit` activity paces frames, walks the camera path and reports each pass's timing to a Messenger Muninn put in the visit's intent. Muninn runs the visits from a foreground service, records the scene's layer through Shizuku and turns the frames into results that Debug info lists.

**Tech Stack:** Kotlin, kotlinx.serialization, coroutines, Jetpack Compose (`android/app`, `android/bench`, `android/bench-contract`), C++20 with Vulkan through libadrenotools and the NDK's glslc (`android/bench/src/main/cpp`), Gradle with Kover, ktlint, detekt and clang-format.

**Spec:** `docs/superpowers/specs/2026-12-19-muninn-benchmark-design.md`: build step 2, "Scene and measuring", with "The scene", "Measuring" and "Architecture".

## Global Constraints

- Driver code never runs as Muninn. The renderer runs only in Muninn Bench's `:visit` process, one visit per process.
- The scene is Sponza from KhronosGroup/Vulkan-Samples-Assets at `e138cf0078bb7c66e35ffe8de7dbfccb41cd70dc`: the 27 files at the top of `scenes/sponza`, 21,799,822 bytes, each checked against the SHA-256 in Task 2, kept in Muninn Bench's `noBackupFilesDir/scene`. Credit: CC BY 3.0, models from Morgan McGuire's Computer Graphics Archive, textures converted to ASTC and the model to glTF by the Khronos Group.
- No scene files, traces or game content in the repo. Tests build tiny glTF, bin and KTX files from hand-written bytes.
- Each pass has a 10-second warm-up and 40 measured seconds. The first pass starts with no pipelines and an empty driver disk cache; the steady pass runs the same path with every pipeline built.
- Results use `recordedMetrics` (average fps, 1% low, stutters) with the visit's target frame rate. Average fps and 1% low come from the steady pass, stutters from the first.
- No turbo: nothing calls `adrenotools_set_turbo`.
- Frame timing happens in Muninn, from SurfaceFlinger, never inside the driver's process.
- The Shizuku shell gains only reads of `/sys/class/kgsl/kgsl-3d0/gpuclk`, `temp` and `thermal_pwrlevel`.
- `CONTRACT_VERSION` goes to 2; both apps ship together.
- minSdk 33. NDK `30.0.16248370`, CMake `3.31.6`, ABIs `arm64-v8a` and `x86_64`. Shaders compile at build time with the NDK's `shader-tools/*/glslc`.
- Prose (CLAUDE.md, app copy, PR text) goes through the humanizer skill. Debug info's button and lines go through the impeccable skill and DESIGN.md (a count and its noun joined by U+00A0, numbers in mono).
- Conventional commits, signed, body lines at most 100 characters.

Left for later steps, by the spec's build order: profiles and their submission switches (dynamic rendering, GENERAL layouts, barriers, push descriptors, pipeline libraries, background compiles, occlusion queries, timeline semaphores, Turnip debug variables) in step 3; sittings in A B C C B A order, cooldowns, rerunning a throttled pass, the settings hold, stored results and the bottom-screen panel in step 4. Here a throttled pass is marked, not rerun.

## Review Focus

- The owner leaves the visit mid-pass (Home, another app, the screen off): the visit ends as interrupted, and no result is made from part of a pass. Pinned by `anInterruptionEndsTheVisit` in Task 5.
- A driver that hangs inside a frame: Muninn gives up after 90 seconds without a message, asks Muninn Bench to clear the visit and moves on. Pinned by `aSilentVisitTimesOutAndIsCleared` in Task 7.
- Shizuku not running when a visit is due: it fails before Muninn Bench draws anything. Pinned by `noShizukuFailsBeforeLaunching` in Task 7.
- A work description with a value out of range (a later profile's bug): the visit fails with the problem named instead of crashing the renderer. Pinned by `aWorkDescriptionWithAProblemFailsTheVisit` in Task 5.
- A `:visit` process left over from a crashed check or visit: it's killed before the next visit launches, so every visit gets a fresh process. Pinned by `preparingClearsLeftovers` in Task 6.

---

### Task 1: The work description and the visit messages

**Files:**

- Create: `android/bench-contract/src/main/kotlin/io/github/theprismsystem/muninn/bench/contract/Scene.kt`
- Modify: `android/bench-contract/src/main/kotlin/io/github/theprismsystem/muninn/bench/contract/Contract.kt` (version, message codes, `BenchJson`)
- Test: `android/bench-contract/src/test/kotlin/io/github/theprismsystem/muninn/bench/contract/SceneTest.kt`

**Interfaces:**

- Produces, in package `io.github.theprismsystem.muninn.bench.contract`:
  - `CONTRACT_VERSION = 2`; `MSG_PREPARE = 4` (Muninn to Muninn Bench, `KEY_JSON` holds a `SceneVisit`), `MSG_PREPARING = 5` (back, `KEY_JSON` holds a `PrepareState`), `MSG_SCENE_EVENT = 6` (visit to Muninn, `KEY_JSON` holds a `SceneEvent`, `replyTo` is the visit's own Messenger), `MSG_CLEAR = 7` (Muninn to Muninn Bench: end any visit process); `KEY_MESSENGER = "messenger"`; `VISIT_ACTIVITY = "io.github.theprismsystem.muninn.bench.visit.VisitActivity"`.
  - `@Serializable enum class PresentMode { FIFO, MAILBOX }`
  - `@Serializable data class WorkDescription(width: Int = 1920, height: Int = 1080, targetFps: Int = 60, presentMode: PresentMode = FIFO, swapchainImages: Int = 3, framesInFlight: Int = 2, trianglesPerDraw: Int = 128, geometryPasses: Int = 4, pipelines: Int = 96, basePipelines: Int = 24, shaderSteps: Int = 16, uniformBytesPerDraw: Int = 256, submitsPerFrame: Int = 2)` with `fun problem(): String?`, the first out-of-range field as `"<field> must be from <min> to <max>"`. Ranges: width and height 64 to 3840, targetFps 10 to 120, swapchainImages 2 to 4, framesInFlight 1 to 3, trianglesPerDraw 1 to 65536, geometryPasses 1 to 256, pipelines 1 to 4096, basePipelines 1 to `pipelines`, shaderSteps 0 to 256, uniformBytesPerDraw 64 to 65536, submitsPerFrame 1 to 16.
  - `@Serializable enum class PassKind { FIRST, STEADY }`
  - `@Serializable data class SceneVisit(contractVersion: Int, driver: PackageRef?, work: WorkDescription, warmUpSeconds: Int = 10, measuredSeconds: Int = 40)`; a null driver is the phone's own.
  - `@Serializable sealed interface SceneEvent` (discriminator `"kind"`): `data object Started` (sent first, before the driver loads, so Muninn can watch the process from the start), `Loaded(properties: DriverProperties)`, `Warming(pass: PassKind, startNs: Long)`, `Measuring(pass: PassKind, startNs: Long, endNs: Long)`, `PassDone(pass: PassKind, frames: Int, gpuNsPerFrame: Long?, pipelinesBuilt: Int)`, `Failed(reason: String)`, `data object Done`. Times are `CLOCK_MONOTONIC` nanoseconds. Each subtype has a lowercase `@SerialName`, as `CheckOutcome`'s do: `started`, `loaded`, `warming`, `measuring`, `passDone`, `failed`, `done`.
  - `@Serializable sealed interface PrepareState` (discriminator `"kind"`, names `downloading`, `ready`, `failed`): `Downloading(what: String, bytes: Long, totalBytes: Long)`, `data object Ready`, `Failed(reason: String)`.
  - `BenchJson.encode`/`decodeVisit`/`decodeEvent`/`decodePrepare` for the three types, with the existing `ignoreUnknownKeys`.

- [ ] **Step 1: Write the failing tests** in `SceneTest.kt`:

```kotlin
@Test fun aPlainWorkDescriptionHasNoProblem() = assertNull(WorkDescription().problem())
@Test fun aZeroDrawSizeIsAProblem() =
    assertEquals("trianglesPerDraw must be from 1 to 65536", WorkDescription(trianglesPerDraw = 0).problem())
@Test fun moreBasePipelinesThanPipelinesIsAProblem() =
    assertEquals("basePipelines must be from 1 to 8", WorkDescription(pipelines = 8, basePipelines = 9).problem())
@Test fun aVisitRoundTrips() // SceneVisit with a PackageRef and a changed WorkDescription equals its decode
@Test fun aStockVisitHasNoDriver() // decodeVisit of encode(SceneVisit(2, null, WorkDescription())).driver == null
@Test fun everyEventRoundTrips() // each SceneEvent subtype, Started and Done included, survives encode and decodeEvent
@Test fun everyPrepareStateRoundTrips()
@Test fun anEventCarriesItsKind() // encode(SceneEvent.Measuring(...)) contains "\"kind\":\"measuring\""
@Test fun unknownFieldsAreIgnored() // decodeEvent of a Warming JSON with an extra field
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench-contract:testDebugUnitTest`
Expected: compilation fails on `WorkDescription`, `SceneVisit`, `SceneEvent`, `PrepareState`.

- [ ] **Step 3: Write `Scene.kt` and the `Contract.kt` additions** as the Interfaces block says. `Contract.kt`'s existing tests that pin version 1 change to 2.

- [ ] **Step 4: Run the contract and both apps' tests**

Run: `cd android && ./gradlew :bench-contract:testDebugUnitTest :app:testDebugUnitTest :bench:testDebugUnitTest`
Expected: all pass (the app's `BenchStatusTest` reads `CONTRACT_VERSION`, so it follows).

- [ ] **Step 5: Commit** `feat(bench): describe the scene's work and the visit's messages`

---

### Task 2: Muninn Bench downloads the scene

**Files:**

- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/SceneFiles.kt`
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/SceneStore.kt`
- Modify: `android/bench/src/main/assets/third-party-notices.txt` (the Sponza credit from Global Constraints, with the asset repository URL at the pinned commit)
- Test: `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/scene/SceneStoreTest.kt`

**Interfaces:**

- Consumes: `Fetch`, `download`, `DownloadResult` from `Download.kt`/`PackageStore.kt`; `TestServer` from the bench tests.
- Produces: `SCENE_COMMIT`; `data class SceneFile(name: String, sizeBytes: Long, sha256: String)`; `val SPONZA: List<SceneFile>`; `const val SCENE_GLTF = "Sponza01.gltf"`; `fun sceneUrl(base: String, name: String): String`; `const val SCENE_BASE = "https://raw.githubusercontent.com/KhronosGroup/Vulkan-Samples-Assets/$SCENE_COMMIT/scenes/sponza"`; `sealed interface ScenePrepared { data class Ready(val dir: File); data class Failed(val reason: String) }`; `class SceneStore(root: File, files: List<SceneFile> = SPONZA, base: String = SCENE_BASE, fetch: Fetch = ::download)` with `fun prepare(progress: (bytes: Long, totalBytes: Long) -> Unit): ScenePrepared`.

`SPONZA`, name, size and SHA-256:

```text
background.ktx  349676  a0d1894bcb5b94447c7b5bd941bd674c91a47dd326b3a60894188487ce65e92e
chain_texture.ktx  87564  7e6244fbff41fb99e04bf132e97c8e6d908489982d3fa14e1bb395cac5cac792
LICENSE.md  350  7faef7881654963d67ba6f9b06c84cf192f43c93a6198656e0aec51c0abd2284
lion.ktx  349676  c58f0fc9807f15e474328336b8a61dd78133263ae7d1ae7f3c4153eb1ee4bb5b
spnza_bricks_a_diff.ktx  349676  fb1e9d50a36028a8eaadf1fc3dd42564f706cacff639df7abb8bfe4bffce4504
Sponza01.bin  10714740  8abc659ba10b9b43f69d2f857e145c5f5a612ccc700cd163f92c1afa3a3fcd1b
Sponza01.gltf  71028  2a86fdc2dc92d7c6a740682c61ec97f3101f489a06443c6823aff85bb990e5f6
sponza_arch_diff.ktx  349676  8cfadfadefba245e48f4e31e0e7800491364244914f73c2477a0c6f040e9b9e4
sponza_ceiling_a_diff.ktx  349676  cd8947b86e44660b2fc38318e53ef78c5490ec55efb69e45a6d739d085a4b3b2
sponza_column_a_diff.ktx  349676  723aff8d09cc731f2637f53b8d73855c4ab72ae2be10836eee7b98d05e160b14
sponza_column_b_diff.ktx  349676  76fe3a88277587e907e0b803ec2cb0f361b1347168fc62ff04f4cb83087b7eee
sponza_column_c_diff.ktx  349676  cb2b47cfc30bb6d52da7fe98a94e22edd50d4e26dab9c8a524203d6b4c15d833
sponza_curtain_blue_diff.ktx  1398256  10876eadb8b9856c22665f72fcdfe842fffa559926197041d872c9b2e96e3b96
sponza_curtain_diff.ktx  1398256  90114be88172a7e3c76206b9846746f9fc77f43a025efb56a90c539a3dff5206
sponza_curtain_green_diff.ktx  1398256  bebb806a76ca7794c76fb7dbfa5cfe581954ff7ca070d0081f718aa26f3d9cee
sponza_details_diff.ktx  349676  ea988f1f176282e63a4619b010a79ff9d6e1cb11fcbce29c4e04f1e57318af8d
sponza_fabric_blue_diff.ktx  349676  95507ba5c9ee16dccb849596a3e58b58f84913910cee2e864bb4edcb6b6c805e
sponza_fabric_diff.ktx  349676  6c96fb23c4d2a0486c2b8f24e0edf5f23a3db083695c6aa29e96ddd2504c202e
sponza_fabric_green_diff.ktx  349676  7bfa8c3baeb636e5c6b37889bed0db1bf1f4e993ec4789baa05a24fc50ec7b65
sponza_flagpole_diff.ktx  349676  8dca4e6c89ef4242fb70596d7673e6d84acd0d6cc659c3c3a9a166c8e38ba1fd
sponza_floor_a_diff.ktx  349676  ac8edac50b6476930228406772ea97b58b7b34f76f192e97f84ebce0b52b90cd
sponza_roof_diff.ktx  349676  962f63d66bec3ce8e1bb4c6abdbea2e43679cc168bc265a95285778c47ce1469
sponza_thorn_diff.ktx  87528  3209f60aef8053d9b3639e850213ff624d1c7585bd5754b4b0140b617927fb0a
vase_dif.ktx  349676  da73ebf6752be82c1d159d09a7c777bf4966a9fcb9b6d6b1a972aa2bf8d7b3b0
vase_hanging.ktx  349676  7e7d9c169c9fe1c4b56db2fc1a256d1ac7d96df4eaa9623e6182a1365af9dc8a
vase_plant.ktx  349676  38db0c445c5ba41ce3b718fe2d549ef77abba8154c25c18cf31ff56d758c8a79
vase_round.ktx  349676  94b69275631983d10a39f82c8793ff3599091901760de320a3a3818825e935fe
```

- [ ] **Step 1: Write the failing tests** with `TestServer` serving two made-up files (`a.bin`, `b.gltf`) whose `SceneFile` entries carry their real SHA-256:

```kotlin
@Test fun downloadsEveryFileOnce() // first prepare is Ready(dir) with both files; second prepare makes 0 requests
@Test fun reportsProgressAcrossAllFiles() // last progress call is (total, total), total = sum of sizes
@Test fun replacesAFileWhoseHashIsWrong() // overwrite a.bin with same-size junk; prepare downloads a.bin only
@Test fun failsWhenAFileDoesntMatch() // server serves wrong bytes for b.gltf:
    // Failed("b.gltf didn't download: the download didn't match GitHub's SHA-256"); no b.gltf left in dir
@Test fun failsOnAnHttpError() // 404 for a.bin: Failed("a.bin didn't download: HTTP 404")
@Test fun sponzaListsTwentySevenFiles() { assertEquals(27, SPONZA.size); assertEquals(21_799_822L, SPONZA.sumOf { it.sizeBytes }) }
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench:testDebugUnitTest --tests '*SceneStoreTest*'`
Expected: compilation fails on `SceneStore`.

- [ ] **Step 3: Write `SceneFiles.kt` and `SceneStore.kt`.** A file present with the right size and SHA-256 is kept; any other is downloaded into `<name>.part` with its SHA-256 and renamed over it. Files outside the list are left alone. A failed file stops `prepare` and deletes its `.part`.

- [ ] **Step 4: Run the bench tests**

Run: `cd android && ./gradlew :bench:testDebugUnitTest`
Expected: all pass.

- [ ] **Step 5: Commit** `feat(bench): download and verify the Sponza scene`

---

### Task 3: Reading the scene

**Files:**

- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/Ktx.kt`
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/Gltf.kt`
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/SceneData.kt`
- Test: `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/scene/KtxTest.kt`, `GltfTest.kt`

**Interfaces:**

- Produces:
  - `class SceneError(message: String) : Exception(message)`
  - `const val ASTC_8X8_SRGB = 0x93D7` (every Sponza texture is this glInternalFormat)
  - `data class KtxLevel(width: Int, height: Int, offset: Int, size: Int)` (offset into `KtxTexture.data`); `class KtxTexture(val width: Int, val height: Int, val levels: List<KtxLevel>, val data: ByteBuffer)` (direct, levels back to back)
  - `fun readKtx(file: File): KtxTexture`
  - `class SceneMesh(val firstIndex: Int, val indexCount: Int, val vertexOffset: Int, val material: Int, val transform: FloatArray)` (column-major 4x4; a plain class, since detekt flags arrays in data classes)
  - `class SceneGeometry(val vertices: ByteBuffer, val vertexCount: Int, val indices: ByteBuffer, val indexCount: Int)`: both buffers direct and little-endian, as JNI reads them. Vertices are 32 bytes each, floats: position xyz, normal xyz, uv. Indices are uint32, local to their mesh.
  - `class Bounds(val min: FloatArray, val max: FloatArray)`, in world space, after each mesh's transform.
  - `class SceneData(val geometry: SceneGeometry, val meshes: List<SceneMesh>, val materialTextures: List<Int>, val textures: List<KtxTexture>, val lightDirection: FloatArray, val bounds: Bounds)`. `materialTextures[m]` indexes `textures`.
  - `fun readScene(gltf: File): SceneData`

- [ ] **Step 1: Write the failing tests.** `KtxTest` builds KTX 1 bytes in the test (64-byte header, no key-value data, then per level a uint32 `imageSize` and the bytes padded to 4): a 16x16 ASTC 8x8 sRGB texture with 2 levels (64 and 16 bytes).

```kotlin
@Test fun readsLevelsBackToBack() // levels == [KtxLevel(16,16,0,64), KtxLevel(8,8,64,16)], data.capacity() == 80
@Test fun aFileThatIsntKtxIsAnError() // "x.ktx isn't a KTX file"
@Test fun anotherFormatIsAnError() // glInternalFormat 0x93B0: "x.ktx isn't ASTC 8x8 sRGB"
@Test fun aCubeIsAnError() // numberOfFaces 6: "x.ktx isn't a single 2D texture"
@Test fun aShortFileIsAnError() // second level cut off: "x.ktx ends before its last level"
```

`GltfTest` writes a glTF with one buffer and two meshes: a quad (4 vertices, 6 UNSIGNED_SHORT indices, material 0) on a node rotated by (0.7071068, 0, 0, 0.7071068), and a triangle (3 vertices, 3 UNSIGNED_BYTE indices, material 1) on a node translated by (10, 0, 0). Both materials name one image each through `textures`. A third node holds `KHR_lights_punctual` light 0 with the identity rotation. The bin is built from float and short arrays in the test; the images are KTX files from the KTX test's builder.

```kotlin
@Test fun interleavesPositionNormalAndUv() // geometry.vertexCount 7, buffers direct; vertex 4 starts with the triangle's first position
@Test fun keepsIndicesLocalToTheirMesh() // meshes[1] has firstIndex 6, indexCount 3, vertexOffset 4; indices 6..8 are 0,1,2
@Test fun appliesTheNodeRotation() // meshes[0].transform maps (0,1,0) to (0,0,1) within 1e-5
@Test fun theLightShinesDownItsNodesMinusZ() // lightDirection == (0,0,-1)
@Test fun boundsAreInWorldSpace() // bounds.max x == 11 for a triangle spanning x 0..1 moved by 10
@Test fun eachMaterialNamesItsTexture() // materialTextures == [0, 1], textures.size == 2
@Test fun aPrimitiveThatIsntTrianglesIsAnError() // mode 1: "mesh 0 isn't triangles"
@Test fun anUnsupportedIndexTypeIsAnError() // componentType 5126 for indices: "mesh 0 has indices of type 5126"
@Test fun aNestedNodeIsAnError() // a node with children: "nested nodes aren't supported"
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench:testDebugUnitTest --tests '*KtxTest*' --tests '*GltfTest*'`
Expected: compilation fails on `readKtx` and `readScene`.

- [ ] **Step 3: Write `Ktx.kt`, `Gltf.kt` and `SceneData.kt`.** Read the glTF with kotlinx.serialization into private `@Serializable` classes holding only the fields used (`ignoreUnknownKeys`). Accessors may have a `byteOffset` and their buffer view a `byteStride`. Images that several materials share are read once. Missing `NORMAL` or `TEXCOORD_0` is an error naming the mesh; `TANGENT` is ignored.

- [ ] **Step 4: Run the bench tests**

Run: `cd android && ./gradlew :bench:testDebugUnitTest`
Expected: all pass.

- [ ] **Step 5: Commit** `feat(bench): read Sponza's glTF and ASTC textures`

---

### Task 4: The frame's plan: draws, the camera path, the pipeline schedule and pacing

**Files:**

- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/Draws.kt`
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/scene/CameraPath.kt`
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/visit/PassClock.kt`
- Test: `DrawsTest.kt`, `CameraPathTest.kt` (scene), `PassClockTest.kt` (visit)

**Interfaces:**

- Produces:
  - `data class Draw(firstIndex: Int, indexCount: Int, vertexOffset: Int, mesh: Int)`; `fun splitDraws(meshes: List<SceneMesh>, trianglesPerDraw: Int): List<Draw>`, in mesh order.
  - `fun cameraAt(seconds: Double, lapSeconds: Double): FloatArray`: eye xyz then target xyz, on a closed Catmull-Rom loop through `SPONZA_PATH`, one lap per `lapSeconds` (a pass is one lap of warm-up plus measured time). `SPONZA_PATH`, eye then target, Y up, in Sponza's world units:

    ```text
    (-1250, 170, -150) -> (0, 250, -100)
    (-500, 190, -200)  -> (500, 300, 0)
    (300, 210, -200)   -> (1200, 300, 100)
    (1100, 230, -50)   -> (0, 350, 300)
    (900, 450, 200)    -> (-500, 300, 0)
    (0, 520, 220)      -> (-1200, 250, 0)
    (-900, 300, 150)   -> (-500, 200, -300)
    ```

  - `class PassClock(warmUpNs: Long, measuredNs: Long, basePipelines: Int, pipelines: Int)` with `fun phase(elapsedNs: Long): PassPhase` (`enum class PassPhase { WARMING, MEASURING, DONE }`) and `fun pipelinesInUse(elapsedNs: Long): Int`: `basePipelines` through the warm-up, then `basePipelines + ceil((pipelines - basePipelines) * measured elapsed / measured)`, capped at `pipelines`, so the last frame of the first pass already uses every pipeline. A draw uses pipeline `draw index % pipelinesInUse`, so each new pipeline is first needed while the first pass is measured.
  - `class Pacer(targetFps: Int)` with `fun next(nowNs: Long, lastNs: Long?): Long`, the time the next frame may start: `lastNs + period`, or `nowNs` when there's no last frame or when `nowNs` is already more than a period past that.

- [ ] **Step 1: Write the failing tests:**

```kotlin
// DrawsTest
@Test fun splitsAMeshIntoDrawsOfTheGivenSize() // 10 triangles, size 4: indexCounts 12, 12, 6 at firstIndex 0, 12, 24
@Test fun keepsEveryIndex() // sum of indexCount == sum of the meshes' indexCount
@Test fun eachDrawKeepsItsMeshAndVertexOffset()
// CameraPathTest
@Test fun theLapStartsAtTheFirstKeyframe() // cameraAt(0.0, 50.0) == (-1250,170,-150, 0,250,-100)
@Test fun theLapCloses() // cameraAt(50.0, 50.0) equals cameraAt(0.0, 50.0) within 1e-3
@Test fun posesAreContinuous() // eyes 1/60 s apart are under 30 units apart, over the whole lap
@Test fun theEyeStaysInsideSponza() // eye x in -1900..1800, y in -100..1400, z in -1150..1100 over the lap
// PassClockTest (warm-up 10 s, measured 40 s, 24 of 96 pipelines)
@Test fun onlyTheBasePipelinesDuringTheWarmUp() // 24 at 0 s and at 9.99 s
@Test fun newPipelinesArriveWhileMeasuring() // 60 at 30 s
@Test fun everyPipelineByTheEnd() // 96 at 49.99 s, at 50 s and after
@Test fun phasesFollowTheClock() // WARMING at 9.99 s, MEASURING at 10 s, DONE at 50 s
@Test fun keepsAnEvenPace() // Pacer(60).next(now = last + 5 ms, last) == last + 16_666_666
@Test fun doesntCatchUpAfterALongFrame() // next(now = last + 50 ms, last) == now
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench:testDebugUnitTest --tests '*DrawsTest*' --tests '*CameraPathTest*' --tests '*PassClockTest*'`
Expected: compilation fails.

- [ ] **Step 3: Write the three files.**

- [ ] **Step 4: Run the bench tests**

Run: `cd android && ./gradlew :bench:testDebugUnitTest`
Expected: all pass.

- [ ] **Step 5: Commit** `feat(bench): plan the scene's draws, camera path and pipelines`

---

### Task 5: The visit loop

**Files:**

- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/visit/VisitLoop.kt`
- Test: `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/visit/VisitLoopTest.kt`

**Interfaces:**

- Consumes: `SceneVisit`, `SceneEvent`, `PassKind` (Task 1); `PassClock`, `Pacer`, `cameraAt` (Task 4).
- Produces:
  - `interface Renderer { fun frame(pose: FloatArray, pipelinesInUse: Int, seconds: Float): Long; val pipelinesBuilt: Int }`. `frame` draws one frame and returns the GPU time of an earlier finished frame in nanoseconds, or `NO_TIMING = -1L`; it throws `RendererFailure(message)` when the driver fails.
  - `class VisitLoop(visit: SceneVisit, renderer: Renderer, nanoTime: () -> Long, sleepUntil: (Long) -> Unit, interrupted: () -> Boolean, send: (SceneEvent) -> Unit)` with `fun run()`. For FIRST then STEADY: send `Warming(pass, start)`; before each frame sleep until the pacer's time, then draw with `cameraAt(elapsed, warmUp + measured)` and the clock's pipelines; at the first frame at or after the warm-up's end send `Measuring(pass, start + warmUp, start + warmUp + measured)`; at the first frame at or after the measured end send `PassDone(pass, frames drawn while measuring, median of the measured frames' GPU times or null when none had one, pipelines built during this pass)`. After both passes send `Done`. A `RendererFailure` sends `Failed(message)` and ends the run; `interrupted()` true sends `Failed("the visit lost the screen")` and ends it. A visit whose `work.problem()` isn't null sends `Failed(problem)` before drawing anything.

- [ ] **Step 1: Write the failing tests** with a fake clock that each fake frame moves forward by a scripted time, and a fake `sleepUntil` that sets the clock:

```kotlin
@Test fun sendsBothPassesInOrder() // events: Warming(FIRST), Measuring(FIRST), PassDone(FIRST), Warming(STEADY), ..., Done
@Test fun measuringStartsAfterTheWarmUp() // Measuring(FIRST).startNs == Warming(FIRST).startNs + 10e9, endNs == startNs + 40e9
@Test fun framesArePaced() // 2 ms fake frames at 60 fps: frame starts 16_666_666 ns apart
@Test fun countsOnlyTheMeasuredFrames() // 60 fps for 40 s: PassDone.frames within 2400 ± 1
@Test fun usesTheMedianGpuTime() // GPU times 5, 9, 7 ms repeating: gpuNsPerFrame == 7_000_000
@Test fun noTimingGivesNull() // renderer returns NO_TIMING: gpuNsPerFrame == null
@Test fun reportsPipelinesBuiltPerPass() // fake renderer counts each pipelinesInUse first seen: FIRST 96, STEADY 0
@Test fun aRendererFailureEndsTheVisit() // throw on frame 10: last event Failed("device lost"), no Done
@Test fun anInterruptionEndsTheVisit() // interrupted after 5 s: last event Failed("the visit lost the screen")
@Test fun aWorkDescriptionWithAProblemFailsTheVisit() // trianglesPerDraw 0: only event is Failed(problem), no frame drawn
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench:testDebugUnitTest --tests '*VisitLoopTest*'`
Expected: compilation fails on `VisitLoop`.

- [ ] **Step 3: Write `VisitLoop.kt`.**

- [ ] **Step 4: Run the bench tests**

Run: `cd android && ./gradlew :bench:testDebugUnitTest`
Expected: all pass.

- [ ] **Step 5: Commit** `feat(bench): run a visit's two passes at the target frame rate`

---

### Task 6: The renderer and the visit activity

**Files:**

- Create: `android/bench/src/main/cpp/vulkan_table.h` (Vulkan with `VK_NO_PROTOTYPES`: one table of global, instance and device functions loaded through `vkGetInstanceProcAddr`/`vkGetDeviceProcAddr`)
- Create: `android/bench/src/main/cpp/driver.h`, `driver.cpp` (`openVulkan`, moved out of `load_check.cpp`, and the driver-properties JSON the load check prints)
- Modify: `android/bench/src/main/cpp/load_check.cpp` (uses `driver.h`; its output doesn't change)
- Create: `android/bench/src/main/cpp/renderer.h`, `renderer.cpp`, `renderer_jni.cpp`, `math.h`
- Create: `android/bench/src/main/shaders/gbuffer.vert`, `gbuffer.frag`, `fullscreen.vert`, `composite.frag`
- Modify: `android/bench/src/main/cpp/CMakeLists.txt` (glslc custom commands writing `${CMAKE_CURRENT_BINARY_DIR}/shaders/<file>.inc` with `-mfmt=c --target-env=vulkan1.1 -O`; glslc found with `file(GLOB ... ${ANDROID_NDK}/shader-tools/*/glslc)`; the new sources)
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/visit/NativeScene.kt` (packing, tested), `NativeRenderer.kt` (`@DeviceOnly`), `VisitActivity.kt` (`@DeviceOnly`), `ScenePreparation.kt`
- Modify: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/BenchService.kt` (`MSG_PREPARE`, `MSG_CLEAR`), `PackageStore.kt` (`kept`), `AndroidVisitHost.kt` (its leftover killing callable on its own), `AndroidManifest.xml`, `proguard-rules.pro`
- Create: `android/bench/src/main/res/values/themes.xml`
- Create: `scripts/validation-layer.sh`; modify `.gitignore` (`android/bench/src/debug/jniLibs/`)
- Test: `NativeSceneTest.kt`, `ScenePreparationTest.kt`, `PackageStoreTest.kt` (additions)

**Interfaces:**

- Consumes: Tasks 1 to 5.
- Produces:
  - `fun packScene(scene: SceneData, draws: List<Draw>, work: WorkDescription): NativeScene`, with `class NativeScene(val buffers: Array<ByteBuffer>, val ints: IntArray, val floats: FloatArray)`. Layouts, which `renderer_jni.cpp` reads in the same order:
    - `buffers`: vertices, indices, then one per texture.
    - `ints`: the work's width, height, presentMode (0 FIFO, 1 MAILBOX), swapchainImages, framesInFlight, geometryPasses, pipelines, shaderSteps, uniformBytesPerDraw, submitsPerFrame; then meshCount, drawCount, textureCount; per mesh its texture index; per draw firstIndex, indexCount, vertexOffset, mesh; per texture width, height, levelCount, then per level width, height, offset, size.
    - `floats`: light direction xyz, bounds min xyz, bounds max xyz, then 16 per mesh.
  - `NativeRenderer` (`@DeviceOnly`), loading `muninnbench`: `external fun create(surface: Surface, paths: Array<String>, buffers: Array<ByteBuffer>, ints: IntArray, floats: FloatArray): String` (five parameters: detekt flags six) (paths: nativeLibDir, tmpDir, driverDir, libraryName, the last two empty for the phone's own driver), returning `{"handle":"<n>","properties":{...}}` or `{"error":"..."}`; `external fun frame(handle: Long, pose: FloatArray, pipelinesInUse: Int, seconds: Float): Long` (`-2` means failed); `external fun pipelinesBuilt(handle: Long): Int`; `external fun error(handle: Long): String`; `external fun destroy(handle: Long)`.
  - `fun parseOpened(text: String): Opened`, with `sealed interface Opened { data class Ready(val handle: Long, val properties: DriverProperties); data class Failed(val reason: String) }`, reading properties as `LoadCheck.parse` does.
  - `PackageStore.kept(ref: PackageRef): Prepared.Ready?`, a member: the unpacked package without downloading.
  - `class ScenePreparation(scene: (progress: (bytes: Long, totalBytes: Long) -> Unit) -> ScenePrepared, packages: Packages, clearLeftovers: suspend () -> Unit)` with `suspend fun prepare(visit: SceneVisit, progress: (PrepareState) -> Unit): PrepareState`: clears leftover visit processes, prepares the scene (`Downloading("the scene", bytes, total)`), then the visit's package if it has one (`Downloading(<package name>, bytes, sizeBytes)`), and ends `Ready` or the first `Failed`.

The renderer, created by `create`: loads the driver as `load_check.cpp` does, makes a Vulkan 1.1-or-newer device with `textureCompressionASTC_LDR` (or fails with "the driver has no ASTC textures"), a swapchain on the surface with the work's present mode (FIFO when MAILBOX isn't offered), image count and the identity transform (swap the extent's sides when the surface reports a 90 or 270 degree transform; `VK_SUBOPTIMAL_KHR` counts as success), and uploads the vertices, indices and every texture with all its levels as `VK_FORMAT_ASTC_8x8_SRGB_BLOCK`. Each frame, in `framesInFlight` slots:

- writes `uniformBytesPerDraw` bytes per draw into a host-visible ring (the model matrix first) and binds them with a dynamic offset;
- records the G-buffer (albedo `R8G8B8A8_UNORM`, normal `A2B10G10R10_UNORM_PACK32`, depth `D32_SFLOAT`, at the work's size) over `geometryPasses` classic render passes that share the draws in order, the first clearing and the rest loading, all storing;
- draws each draw with material pipeline `draw % pipelinesInUse`, building a pipeline on first use while the frame waits. Pipelines differ by specialisation constants 0 (pipeline index) and 1 (`shaderSteps`, the fragment shader's loop count), with no `VkPipelineCache`;
- composites albedo times the light's N·L plus ambient onto the swapchain (Task 9 replaces this with the full frame);
- splits its command buffers into `submitsPerFrame` submits at render-pass boundaries, the first waiting on the acquire and the last signalling the present and the slot's fence;
- writes a timestamp at the frame's start and end, and returns the slot's previous frame's GPU time once its fence has signalled (`NO_TIMING` when the queue's `timestampValidBits` is 0).

The renderer enables `VK_LAYER_KHRONOS_validation` and `VK_EXT_debug_utils` only when `debug.muninn.validation` is `1` (read with `__system_property_get`) and the loader lists the layer (only the phone's own driver goes through the loader), so timed runs never carry it. It logs each message to logcat under `MuninnBench`.

`VisitActivity` runs in `:visit`, exported with `android:permission="${benchPermission}"`, `excludeFromRecents`, no `screenOrientation` (lint flags it; the Thor's top screen is landscape), a black full-screen theme, every config change handled, the screen kept on and the system bars hidden. It reads `SceneVisit` from `KEY_JSON` and the Messenger from `KEY_MESSENGER` (no Messenger or no JSON: finish). Every event goes out as `MSG_SCENE_EVENT` with `replyTo` set to the activity's own Messenger; `Started` goes out in `onCreate`, before anything else. On a render thread it: rejects another contract version with `Failed("Muninn and Muninn Bench were built from different contract versions")`; empties `cacheDir/driver-cache` and sets `MESA_SHADER_CACHE_DIR` to it before the driver loads; finds the package with `kept` (`Failed("the package isn't downloaded")` when missing) and the scene with `readScene` (`SceneError` becomes `Failed`); creates the renderer once the surface exists (`Loaded` or `Failed`); and runs `VisitLoop` with `System.nanoTime`, `LockSupport.parkNanos` and `interrupted` true once the surface is destroyed or the activity stops. `surfaceDestroyed` sets that flag and joins the render thread (up to 5 seconds) before it returns, so the renderer never draws to a destroyed surface and the visit ends as interrupted, not as a driver failure. Then it destroys the renderer, finishes, and kills its process in `onDestroy`.

`BenchService` takes `MSG_PREPARE` when no check or preparation is running (otherwise it answers `PrepareState.Failed("Muninn Bench is busy")`), starts itself as it does for checks, runs `ScenePreparation` with the scene in `noBackupFilesDir/scene` and the drivers in `noBackupFilesDir/drivers`, and sends each state as `MSG_PREPARING` to that `MSG_PREPARE`'s own `replyTo`, never the last client's. `MSG_CLEAR` kills any `:visit` process.

`scripts/validation-layer.sh` downloads `https://github.com/KhronosGroup/Vulkan-ValidationLayers/releases/download/vulkan-sdk-1.4.370.0/android-binaries-1.4.370.0.zip` into a temporary folder, checks SHA-256 `fc64f2a2276d78fbc77b9b35fe186d6ac835ff2585a89305d9b2d2c5eff63bf2`, and copies `libVkLayer_khronos_validation.so` for `arm64-v8a` and `x86_64` into `android/bench/src/debug/jniLibs/<abi>/`, which git ignores. Only development builds use it; CI never runs it.

- [ ] **Step 1: Write the failing tests:**

```kotlin
// NativeSceneTest, with a two-mesh SceneData built in the test
@Test fun intsStartWithTheWork() // packScene(...).ints[0..9] == [1920,1080,0,3,2,4,96,16,256,2]
@Test fun theCountsFollowTheWork() // ints[10..12] == [2, drawCount, textureCount]
@Test fun drawsFollowTheMeshTextures() // the first draw's four ints sit right after the per-mesh texture indices
@Test fun eachLevelIsListed() // a 2-level texture: width, height, 2, then (16,16,0,64), (8,8,64,16)
@Test fun floatsCarryLightBoundsAndTransforms() // floats.size == 9 + 16 * meshCount
@Test fun buffersAreVerticesIndicesThenTextures()
@Test fun readsAnOpenedRenderer() // parseOpened("{\"handle\":\"42\",\"properties\":{...}}") == Ready(42, properties)
@Test fun readsAFailure() // parseOpened("{\"error\":\"no ASTC\"}") == Failed("no ASTC")
// ScenePreparationTest, with fakes
@Test fun preparingClearsLeftovers() // clearLeftovers runs before the scene is prepared
@Test fun aStockVisitPreparesOnlyTheScene() // packages.prepare never called; ends Ready
@Test fun aPackageVisitPreparesBoth() // states: Downloading("the scene"...), Downloading(name...), Ready
@Test fun aSceneFailureStopsThere() // Failed(reason); packages.prepare never called
// PackageStoreTest
@Test fun keptFindsAnUnpackedPackage() // after prepare, kept(ref) == the same Ready
@Test fun keptIsNullForAnotherZip() // a ref with another sha256: null
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :bench:testDebugUnitTest`
Expected: compilation fails on `packScene`, `parseOpened`, `ScenePreparation`, `kept`.

- [ ] **Step 3: Write the Kotlin** (`NativeScene.kt`, `ScenePreparation.kt`, `kept`), run the tests to green, then the native code, shaders, `NativeRenderer`, `VisitActivity`, the `BenchService` messages, the manifest, theme, ProGuard rule (`-keep class io.github.theprismsystem.muninn.bench.visit.NativeRenderer { native <methods>; }`) and the script.

- [ ] **Step 4: Run Muninn Bench's checks**

Run: `scripts/check-android.sh all > /tmp/claude-1000/s/522723902578/scratchpad/t6-check.log 2>&1; tail -20 /tmp/claude-1000/s/522723902578/scratchpad/t6-check.log`
Expected: lint (with clang-format), tests and both builds pass. Drawing on a device is checked end to end in Task 8.

- [ ] **Step 5: Commit** `feat(bench): draw Sponza's geometry from a work description in a visit`

---

### Task 7: Muninn measures a visit

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/SceneRun.kt`
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/GpuSamples.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/ShellCommand.kt` (the three kgsl files), `FrameCapture.kt` (`record` takes `startNs`), `RunCapture.kt` (`coversWindow`)
- Test: `SceneRunTest.kt`, `GpuSamplesTest.kt` (benchmark), `ShellCommandTest.kt`, `FrameCaptureTest.kt`, `RunCaptureTest.kt` (additions)

**Interfaces:**

- Consumes: `SceneVisit`, `SceneEvent`, `PrepareState` (Task 1); `FrameCapture`, `recordedMetrics`, `RecordedMetrics`, `Shell`.
- Produces:
  - `FrameCapture.record(layer, durationNs, startNs: Long = nanoTime(), stopped, onPoll)`: frames from `startNs`.
  - `fun coversWindow(frameTimesNs: List<Long>, durationNs: Long): Boolean`; `coversCapture(frames)` becomes `coversWindow(frames, CAPTURE_SECONDS * NS_PER_SECOND)`.
  - `GPU_CLOCK_FILE`, `GPU_TEMP_FILE`, `GPU_THERMAL_FILE` (`/sys/class/kgsl/kgsl-3d0/gpuclk`, `temp`, `thermal_pwrlevel`), allowed by `allowedCommand` for `cat` only.
  - `data class GpuSample(clockHz: Long?, tempC: Double?, thermalLevel: Int?)`; `fun parseGpuSample(clock: String?, temp: String?, thermal: String?): GpuSample` (`temp` is millidegrees); `class GpuSampler(shell: Shell)` with `suspend fun sample(): GpuSample` (a file the shell can't read gives null); `data class GpuWatch(clockMinHz: Long?, clockMaxHz: Long?, thermalLevelMax: Int?, tempMaxC: Double?)` with `val throttled: Boolean?` (thermal level above 0; null when no sample read one); `fun watch(samples: List<GpuSample>): GpuWatch`.
  - `sealed interface VisitSignal { data class Event(val event: SceneEvent); data object Died; data class NotStarted(val reason: String) }`
  - `interface BenchLink { suspend fun prepare(visit: SceneVisit, progress: (PrepareState) -> Unit): PrepareState; fun launch(visit: SceneVisit): ReceiveChannel<VisitSignal>; fun clear() }`
  - `sealed interface VisitStage { data class Preparing(val state: PrepareState.Downloading); data object Loading; data class Warming(val pass: PassKind); data class Measuring(val pass: PassKind) }`
  - `data class PassCapture(metrics: RecordedMetrics?, complete: Boolean)`; `data class PassResult(capture: PassCapture, reported: SceneEvent.PassDone, gpu: GpuWatch, batteryTempC: Double)` (grouped so no constructor reaches detekt's seven parameters)
  - `sealed interface VisitOutcome { data class Measured(val properties: DriverProperties, val first: PassResult, val steady: PassResult); data class Failed(val reason: String) }`, with `Measured.averageFps`, `onePercentLowFps` (steady) and `stuttersPerMinute` (first: stutters × 60 / durationS), each null without metrics.
  - `class SceneRun(bench: BenchLink, capture: FrameCapture, shell: Shell, batteryTempC: suspend () -> Double, benchPackage: String, signalTimeoutMs: Long = 90_000)` (it makes its `GpuSampler` from `shell`) with `suspend fun run(visit: SceneVisit, stage: (VisitStage) -> Unit): VisitOutcome`.

`run`: checks the shell with `dumpsys SurfaceFlinger --list` (`ShellUnavailable` gives `Failed("Shizuku isn't running")` before anything starts); prepares (`Failed` passes its reason on); launches and reads signals, each within `signalTimeoutMs` (otherwise `Failed("Muninn Bench stopped answering")`). Once launched, any end but `Done` (a failure, a timeout, cancellation) calls `bench.clear()` in a `finally`, so no visit stays on screen. On `Warming` it looks for the bench package's layer every 500 ms until found; on `Measuring` it records that layer from `startNs` for `endNs - startNs` while sampling the GPU every second, failing with "Muninn couldn't find the scene's frames" when no layer was found. On `PassDone` it finishes that capture and builds the pass's result, with `complete` from no gaps and `coversWindow`. `Failed` passes the visit's reason on, `Started` shows `Loading`; `Died` before `Done`, from `Started` on, gives `Failed("the driver crashed the visit")`, and `NotStarted` passes its reason on. A Shizuku loss during a capture gives `Failed("Shizuku stopped answering")`. `Done` after both passes gives `Measured`.

- [ ] **Step 1: Write the failing tests.** `SceneRunTest` runs under `runTest` with the scheduler's time as `nanoTime`, a fake `BenchLink` whose channel the test feeds, and a fake shell that lists `SurfaceView[io.github.theprismsystem.muninn.bench.debug/io.github.theprismsystem.muninn.bench.visit.VisitActivity](BLAST)#7` and answers `--latency` with frames every 16,666,666 ns up to the scheduler's time (and, where a test says so, one 100 ms gap in the first pass):

```kotlin
@Test fun aCleanVisitMeasuresBothPasses() // steady averageFps within 60 ± 0.5; stuttersPerMinute 0; both complete
@Test fun aStutterInTheFirstPassCounts() // first.metrics.stutters == 1; steady unaffected
@Test fun aThermalLevelMarksThePassThrottled() // thermal_pwrlevel answers 2 during the first pass: first.gpu.throttled == true
@Test fun anUnreadableThermalLevelIsUnknown() // cat fails: gpu.throttled == null
@Test fun aDeathBeforeLoadedFails() // Started then Died -> Failed("the driver crashed the visit"), clear() called
@Test fun aFailureAfterLaunchClearsTheVisit() // no layer: clear() called once
@Test fun aCancelledVisitIsCleared() // cancel the run while measuring: clear() called
@Test fun aMeasuredVisitIsntCleared() // Done: clear() never called
@Test fun aFailedVisitPassesItsReason() // Event(Failed("device lost")) -> Failed("device lost")
@Test fun aDeadVisitFails() // Died after Loaded -> Failed("the driver crashed the visit")
@Test fun deathAfterDoneIsIgnored() // Done then Died -> Measured
@Test fun aSilentVisitTimesOutAndIsCleared() // no signal for 90 s -> Failed("Muninn Bench stopped answering"), clear() called
@Test fun noShizukuFailsBeforeLaunching() // shell throws ShellUnavailable: Failed("Shizuku isn't running"), launch never called
@Test fun aPrepareFailureStopsBeforeLaunching()
@Test fun noLayerFails() // --list has no bench layer -> Failed("Muninn couldn't find the scene's frames")
// GpuSamplesTest
@Test fun readsTheThorsFiles() // parseGpuSample("615000000", "42800", "0") == GpuSample(615_000_000, 42.8, 0)
@Test fun junkIsNull() // parseGpuSample("cat: denied", null, "x") == GpuSample(null, null, null)
@Test fun throttledNeedsALevelAboveZero()
@Test fun watchKeepsTheClockRange() // samples at 615 and 680 MHz: clockMinHz 615_000_000, clockMaxHz 680_000_000
// ShellCommandTest
@Test fun allowsTheGpuClockTemperatureAndThermalLevel()
@Test fun refusesOtherKgslFiles() // cat /sys/class/kgsl/kgsl-3d0/devfreq/governor is refused
// FrameCaptureTest
@Test fun recordsFromAGivenStart() // frames before startNs are dropped; times are from startNs
// RunCaptureTest
@Test fun coversAFortySecondWindow()
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: compilation fails on `SceneRun`, `GpuSampler`, `coversWindow`.

- [ ] **Step 3: Write `GpuSamples.kt`, `SceneRun.kt` and the capture changes.**

- [ ] **Step 4: Run the app's tests**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: all pass, the existing capture and recorder tests included.

- [ ] **Step 5: Commit** `feat(android): measure a scene visit's passes from SurfaceFlinger`

---

### Task 8: Run the benchmark from Debug info

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/BenchmarkRun.kt` (the visit list and the run's state, tested), `AndroidBenchLink.kt` (`@DeviceOnly`), `recording/BenchmarkService.kt` (`@DeviceOnly`)
- Modify: `app/DebugReport.kt` (`withSceneBenchmark`), `app/BenchLines.kt` (`benchmarkLines`), `ui/screens/DebugScreen.kt` (`BenchTools` gains `benchmark: StateFlow<BenchmarkState>`, `start: () -> Unit`, `stop: () -> Unit`; a Benchmark button after Check drivers that reads Stop benchmark while running), `MainActivity.kt`, `AndroidManifest.xml` (the service, `specialUse`, "Times the frames of the scene benchmark"), `res/values/strings.xml`
- Test: `BenchmarkRunTest.kt`, `DebugReportTest.kt` (additions)

**Interfaces:**

- Consumes: Tasks 1 and 7; `BenchReport`, `CheckOutcome.Loads`.
- Produces:
  - `fun benchmarkVisits(report: BenchReport?, work: WorkDescription = WorkDescription()): List<SceneVisit>`: the phone's own driver, every package whose outcome is `Loads` in the report's order, then the phone's own driver again, so the two stock visits show whether the driver caches were emptied.
  - `data class VisitLine(label: String, stage: VisitStage?, outcome: VisitOutcome?)` (label "stock" or the package's name); `data class BenchmarkState(running: Boolean, lines: List<VisitLine>)`; `class BenchmarkRun(run: suspend (SceneVisit, (VisitStage) -> Unit) -> VisitOutcome, publish: (BenchmarkState) -> Unit)`, given `SceneRun::run` with `suspend fun run(visits: List<SceneVisit>)`: lines start waiting, each visit runs in turn, and cancelling stops after clearing the current visit.
  - `fun benchmarkLines(state: BenchmarkState?, canDrawOverApps: Boolean): List<DebugLine>` and `withSceneBenchmark(sections, lines)`, a "Scene benchmark" section right after "Driver packages". Lines: "Scene", "Sponza, CC BY 3.0"; per visit its label and one of "waiting", "downloading the scene, 5.0 of 20.8 MB" (the app's MB are MiB), "loading", "first pass, warming up", "first pass, measuring", "steady pass, measuring", "58.9 fps, 1% low 41.2, 3.0 stutters a minute, GPU 9.8 ms, 96 pipelines, 615 to 680 MHz" (with ", throttled" when a pass was), or `fails: <reason>`. The fps, 1% low and GPU time are the steady pass's, the stutters and pipelines the first pass's, and the clock range covers both. Without the overlay permission one line says "Muninn needs permission to draw over other apps to start each visit". Prose values use `mono = false`.
  - `AndroidBenchLink(context, benchPackage)`: binds `BenchService` itself for as long as the run lasts, apart from the activity's `BenchConnection`. `prepare` sends `MSG_PREPARE` with its own reply Messenger and returns at `Ready` or `Failed`; 60 seconds without a state give `Failed("Muninn Bench stopped answering")` and a dropped connection `Failed("Muninn Bench stopped")`. `clear` sends `MSG_CLEAR`. `launch` makes a Messenger on the main looper, starts `VISIT_ACTIVITY` with `FLAG_ACTIVITY_NEW_TASK` on `Display.DEFAULT_DISPLAY`, links to the death of `Started`'s `replyTo` (a `RemoteException` from `linkToDeath` means it already died) and posts `Died` through the same Handler, so an event that arrived first is read first. An exception from `startActivity` becomes `NotStarted(<message>)`. Muninn holds the overlay permission, which lets it start each visit while its own activity is behind the scene.
  - `BenchmarkService`, a foreground service like `RunService`, runs `BenchmarkRun` in its own scope with the shared `Recorders` capture and shell, publishes to a process-wide `StateFlow<BenchmarkState>`, and stops itself when the run ends or Stop is pressed.

- [ ] **Step 1: Write the failing tests:**

```kotlin
// BenchmarkRunTest
@Test fun stockComesFirstAndLast() // report with 2 loading packages: drivers == [null, a, b, null]
@Test fun onlyPackagesThatLoadAreBenchmarked() // a Fails package is left out
@Test fun noReportBenchmarksStockTwice()
@Test fun linesFollowEachVisit() // fake run function: published states go waiting -> stage -> outcome per line
@Test fun stoppingEndsTheRun() // cancel during visit 2: running false, visits 3 and 4 still waiting
// DebugReportTest
@Test fun theBenchmarkSectionFollowsDriverPackages()
@Test fun aMeasuredVisitShowsItsNumbers() // the measured line above, NBSP before MB, ms, pipelines
@Test fun aThrottledPassIsMarked()
@Test fun aFailedVisitSaysWhy()
@Test fun withoutTheOverlayPermissionTheSectionSaysSo()
```

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: compilation fails on `benchmarkVisits`, `BenchmarkRun`, `benchmarkLines`.

- [ ] **Step 3: Write `BenchmarkRun.kt` and the lines**, run the tests to green, then the Android parts. The button and lines go through the impeccable skill.

- [ ] **Step 4: Run the Android checks**

Run: `scripts/check-android.sh all > /tmp/claude-1000/s/522723902578/scratchpad/t8-check.log 2>&1; tail -20 /tmp/claude-1000/s/522723902578/scratchpad/t8-check.log`
Expected: lint, tests and builds pass.

- [ ] **Step 5: Run it on the `muninn-thor` emulator with the validation layer**

Run `scripts/validation-layer.sh`, build and install both debug apps, start Shizuku and allow the overlay (CLAUDE.md), and press Data > Debug info > Benchmark.
Set `adb shell setprop debug.muninn.validation 1` first. Expected: no package loads on the emulator, so the run is the two stock visits; the scene downloads once; each stock line goes through loading, both passes and a measured line (SwiftShader's numbers are low; that's fine); `adb logcat -d -s MuninnBench` shows no `Validation Error`; and `adb exec-out screencap -p` during a pass shows Sponza.

- [ ] **Step 6: Commit** `feat(android): run the scene benchmark from Debug info`

---

### Task 9: The full frame

**Files:**

- Create: `android/bench/src/main/cpp/frame_passes.cpp` (and a header if `renderer.cpp` needs one)
- Create: `android/bench/src/main/shaders/depth.vert`, `lighting.frag`, `particles.vert`, `particles.frag`, `bloom_down.frag`, `bloom_up.frag`, `tonemap.frag`, `ui.vert`, `ui.frag`
- Delete: `android/bench/src/main/shaders/composite.frag`
- Modify: `android/bench/src/main/cpp/renderer.cpp`, `CMakeLists.txt`

**Interfaces:**

- Consumes: the renderer from Task 6. `NativeRenderer`'s JNI doesn't change.
- Produces: each frame now draws, in this order:
  1. a 2048x2048 `D32_SFLOAT` shadow map from the scene's light, orthographic over the scene's bounds, every mesh as one draw with one depth-only pipeline;
  2. the G-buffer passes from Task 6;
  3. lighting: a full-screen pass into an `R16G16B16A16_SFLOAT` target at the work's size, with the G-buffer, the shadow map (4-tap PCF) and the light;
  4. particles: 4,096 instanced billboards drifting through the court, blended additively into the HDR target, tested against the G-buffer's depth without writing it;
  5. bloom: a bright-pass into half size, then down to 1/4, 1/8 and 1/16, and back up with additive blending, 7 passes;
  6. tone mapping and the UI: one pass onto the swapchain, an ACES-style curve over HDR plus bloom, then 32 alpha-blended rectangles drawn as a HUD.

  The pipelines beyond the material ones are built at create time and don't count in `pipelinesBuilt`. `submitsPerFrame` splits the frame's render passes evenly across the submits.

- [ ] **Step 1: Write the passes and shaders.** Native code has no unit tests (Kover measures Kotlin only); the emulator run is the check.

- [ ] **Step 2: Run the Android checks**

Run: `scripts/check-android.sh all > /tmp/claude-1000/s/522723902578/scratchpad/t9-check.log 2>&1; tail -20 /tmp/claude-1000/s/522723902578/scratchpad/t9-check.log`
Expected: lint (clang-format), tests and builds pass.

- [ ] **Step 3: Run the benchmark on the emulator again**

Expected: the stock visits measure, logcat shows no `Validation Error`, and a screenshot during a pass shows lit Sponza with shadows, particles, bloom and the HUD rectangles.

- [ ] **Step 4: Commit** `feat(bench): draw a game's frame: shadows, lighting, particles, bloom and a HUD`

---

### Task 10: On the Thor, and the docs

**Files:**

- Modify: `CLAUDE.md` (Muninn Bench's paragraph: the scene download, visits and Debug info's Benchmark; the Shizuku service's list of commands gains the GPU's clock, temperature and thermal level; `scripts/validation-layer.sh`)
- Modify: `docs/superpowers/specs/2026-12-19-muninn-benchmark-design.md` (only where the Thor shows the design wrong, under "Left to the builder": how heat shows in the kgsl files, and whether the driver caches were emptied)

- [ ] **Step 1: Check the Thor is free.** `adb shell dumpsys power | grep mWakefulness=` must say `Awake` and `dumpsys activity activities | grep topResumedActivity` must show no game. Otherwise skip to Step 3 and leave the Thor run to the PR's validation steps.

- [ ] **Step 2: Run the benchmark on the Thor.** Install both debug apps, leave `debug.muninn.validation` unset, press Check drivers, then Benchmark.
      Expected: stock and every package that loads measure, with no visit crashing Muninn or Muninn Bench; the two stock visits' first passes agree within 10% on stutters a minute, which shows the driver caches were emptied; and the GPU samples show whether `thermal_pwrlevel` ever leaves 0. Record the table of results for the PR.

- [ ] **Step 3: Update CLAUDE.md** and run the prose through the humanizer skill. Update the design only where Step 2 contradicts it.

- [ ] **Step 4: Run every check once more**

Run: `scripts/check-base.sh all && scripts/check-android.sh all > /tmp/claude-1000/s/522723902578/scratchpad/t10-check.log 2>&1; tail -20 /tmp/claude-1000/s/522723902578/scratchpad/t10-check.log`
Expected: all pass.

- [ ] **Step 5: Commit** `docs: describe the scene benchmark in Muninn Bench`
