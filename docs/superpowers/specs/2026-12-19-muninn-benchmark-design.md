# Muninn built-in benchmark

## Why

A recorded run costs the owner a minute of play per driver, plus a warm-up, plus a switch in
the player's settings. Comparing ten drivers for one game takes most of an evening, so the
dataset fills slowly and owners guess. The Thor has about 25 driver packages that load, and
which one is fastest changes from player to player and from game to game.

The benchmark draws a game-like scene on every driver the owner ticks, with no switching in
the player, and reports the same numbers a recorded run does. Each player draws a frame in
its own way and changes how it draws depending on the driver it detects, so the benchmark
draws the scene the way the chosen player would. Its results estimate what a recorded run
would show, and are labelled as estimates.

A throwaway spike in December 2026 timed isolated patterns (passes, draws, uploads, compute)
with one code path for every driver, and Turnip T31v2 came out slower than the stock driver
on most of them. The owner's recorded Peanuts Native session of Sonic X Shadow Generations on
a Thor Max had Turnip T31 ahead: 57.4 fps average against 47.6, a 1% low of 29.9 against
15.0, and 141 stutters a minute against 590. A neutral test misses what the players do
differently on each driver.

## Terms

- **Package:** one driver zip from a GitHub release. A release often holds several (K11MCH1's
  Turnip R8 comes as standard, Gmem and Sysmem builds).
- **Profile:** how one player draws: which drivers it tells apart and what it does on each,
  how it submits work, and what its shaders look like. A profile is written for one version
  of the player.
- **Visit:** one driver drawing the scene once, in a Muninn Bench process of its own.
- **Pass:** one lap of the scene's camera path inside a visit: a first pass with nothing
  compiled, then a steady pass with everything compiled.
- **Sitting:** a stretch of visits the owner runs in one go, starting and ending with stock.

## Goals

- Every driver package that loads on the owner's Thor can be benchmarked, from the catalog's
  sources, downloaded by Muninn from GitHub.
- One profile per player, starting with Peanuts Native and Eden Duo, each written from the
  player's source and tied to the player version it was written for.
- For Peanuts Native and Asterwake, the per-game rules that change GPU work on the Thor are
  applied for the game the owner picks.
- Results use the recorded-run numbers: average fps, 1% low and stutters per minute, measured
  from SurfaceFlinger's present times.
- A profile counts as checked once its results match recorded runs (see "When a profile
  counts as checked").

## Non-goals

- Publishing benchmark results. They stay on the phone until profiles are checked; sharing
  them gets its own design.
- Drivers that ship inside a player and nowhere else (Asterwake's bundled Turnip, Azahar RF's
  own build). They aren't on GitHub as packages.
- OpenGL players, and players with no profile yet.
- Changing the driver a player uses. The benchmark draws its own scene.

## Anti-goals

- A benchmark that ranks drivers differently from how the players run them. That is what
  the spike did, and it would steer owners to the wrong driver.
- Results presented as measurements of the game. Every screen that shows one says it is an
  estimate.
- Muninn hosting, bundling or caching driver binaries anywhere but the owner's phone.
- Driver code running with Muninn's identity.
- Code copied from the players. Peanuts Native, Asterwake and Eden Duo are GPL-3.0 and Muninn
  is MIT, so profiles describe what a player does, in Muninn's own code and tables, with the
  player commit they were read from.
- Game content of any kind: no traces, no shaders or assets taken from games.

## Constraints

- The Thor runs Android 13 (API 33). Base, Pro and Max have an Adreno 740 with the stock
  Qualcomm driver V@0676.53 (Vulkan driverVersion 512.676.53). The Lite has an Adreno 650.
- Drivers load through libadrenotools (BSD-2-Clause), the same library the players use.
  `adrenotools_open_libvulkan` needs the app's native libraries extracted
  (`useLegacyPackaging = true`) and loads one driver per process.
- No turbo. `adrenotools_set_turbo` pinned 615 MHz instead of 680 MHz in 3 of 12 spike
  runs, about 10% slower; without it the GPU reaches 680 MHz under load by itself. The one
  exception is a profile whose player turns turbo on by default (see Eden Duo).
- A package's `meta.json` minimum Android level isn't trusted. Qualcomm 840 claims API 35
  and v3kt0r's Turnip claims API 34; both load on the Thor's Android 13.
- The scene is Sponza from KhronosGroup/Vulkan-Samples-Assets (CC BY 3.0: textures converted
  to ASTC in `.ktx`, models from Morgan McGuire's Computer Graphics Archive). About 22 MB in
  28 files. The app credits it where the benchmark is shown and in its licences.
- Driver code never runs as Muninn. Android 13's SELinux policy forbids isolated processes
  from opening the GPU (`neverallow isolated_app gpu_device`), so a driver has the full
  identity of the app that loads it. Drivers therefore run only in Muninn Bench, a second
  app with its own Android user that holds none of Muninn's keys or data. A malicious
  package can't sign sessions with Muninn's key or read its outbox.
- The repository's data rules hold: no driver binaries in the repo, the catalog holds names
  and links only, no raw device IDs anywhere.

## Approaches considered

1. **Neutral tests weighted per player.** The spike's approach, and the old spec's plan:
   compile time, draw overhead, fill, passes, uploads and compute, one code path, weighted
   to fit each player. Rejected: the spike ranked Turnip below stock where the owner's
   players rank it above, and no weighting fixes a test that exercises the wrong path.
2. **The same scene, drawn the way each player draws it (chosen).** One renderer and one
   scene, with a profile per player deciding how the work is cut up and submitted and what
   the player does differently on each driver. It costs a profile per player, written from
   source, and checking against recorded runs.
3. **Replaying recorded traces of real games.** GFXReconstruct traces need rebinding to move
   between drivers, carry the game's own shaders and textures, and couldn't be shared.
   Rejected.

The owner picked 2.

## What the owner does

Record gets a Benchmark entry next to the session start. The owner picks a player (only
players with a profile are offered), a game from the player's consoles (their own games
first, as in Record's game picker), the target frame rate (as in a session, default 60), and
ticks drivers. Stock is always included.

Most games have no per-game rules, and for them the work is the profile's default. Such a
result is saved once per profile and shown for any game without rules, saying that no
game-specific rules applied, so one estimate isn't stored under many game names. A game with
rules gets its own result.

The driver list shows every package of every catalog source for the Thor's GPU family,
grouped by source and release, newest first. A package not yet downloaded shows its size;
one that failed its load check shows why and can't be ticked. Muninn Bench downloads the
ticked packages from GitHub into its own private folder and checks each loads, and Muninn
then plans the sittings. Without Muninn Bench installed, the Benchmark entry says where to
get it.

Before each sitting Muninn reads the Thor's performance mode, fan setting and clock caps as
Record does, and waits for the same cooldown as a recorded run. The scene then draws full
screen on the top screen. The bottom screen shows the driver, the pass, the time left and
the live frame rate. The owner can stop between visits; a stopped sitting is thrown away,
and finished sittings are kept, so a long list of drivers can run across several evenings.

Results show per driver: average fps, 1% low and stutters per minute, each with its change
against stock from the same sitting, under an "Estimate" label that names the profile, the
player version it was written for and whether it has been checked.

## Driver packages

### The catalog

The catalog's sources gain the three missing from it, all of which load on the Thor:

| id               | Repository                      | Notes                                                     |
| ---------------- | ------------------------------- | --------------------------------------------------------- |
| `faux123-turnip` | `faux123/turnip-faux123-driver` | `turnip_faux123_v<version>[-turbo].adpkg.zip`             |
| `v3kt0r-turnip`  | `v3kt0r-87/Mesa-Turnip-Builder` | Only the `*-EMULATOR.zip` assets are adrenotools packages |
| `turnipz-sd865`  | `AlexSanz0902/turnip-sd865-z`   | Built for the Snapdragon 865 (Thor Lite)                  |

`whitebelyash-turnip-ci` targets the 6xx, 7xx and 8xx families, not just 8xx: its stable and
mainline builds load on the Adreno 740. The families of every source are checked against
its README when the source is added.

Each release in the published catalog lists its packages: asset name, download URL and size.
A source can carry package rules, regular expressions on the asset name, to leave assets out
(Magisk modules, bare `.so` files) or to narrow a package's GPU families where the release
mixes them (StevenMXZ's Gen8 builds, `turnip_a8xx`). With no rules, every `.zip` asset is a
package for the source's families. The nightly `releases` step reads assets from the same
GitHub response it reads releases from.

### On the phone

Muninn tells Muninn Bench which packages to fetch: URL, size and GitHub's SHA-256 digest of
the asset where GitHub gives one. Muninn Bench downloads each into its `noBackupFilesDir/drivers`,
one folder per package, checks the digest, unpacks it, and reads its `meta.json` for the
library name. A zip without a `meta.json` or whose library isn't in it fails the check.

The load check runs in a fresh Muninn Bench process, as the benchmark visits do. It loads the
driver, creates a Vulkan instance and device, and records `driverID`, `driverVersion`,
`driverName`, `driverInfo`, the Vulkan version and the device's extensions and features.
Muninn Bench keeps the result with the zip's SHA-256, checks again only when the zip changes,
and hands the result to Muninn. The profiles' driver checks read these properties.

Neither app sends a package anywhere. Packages stay until the owner removes them from the
driver list.

### Packages in recorded sessions

Recorded sessions name a source and a release today, so a session can't say which of a
release's packages ran. The driver reference for a custom driver gains the package's asset
name, optional so stored sessions stay valid. Record asks for the package when a release has
more than one. Scoring keeps pooling results by release and adds the package to `runs.csv`
and the session export, so splitting results by package can be decided once there is data
to split.

## Player profiles

A profile has three parts.

**Driver checks.** The rules the player applies to the driver it finds: by `driverID`,
`driverVersion`, the GPU's device ID, and which extensions and features the driver offers.
They are written as data with the player source line each comes from, and they decide the
rest of the profile for that driver.

**How the player submits work.** The render pass API, attachment load and store ops and
layouts, passes, draws and barriers per frame, how descriptors and per-draw data are bound,
which state is dynamic, how pipelines get built and when a draw waits for one, how many
submits per frame and how they're synchronised, occlusion queries, frames in flight and the
present mode.

**Shader shape.** What the player's shaders look like to the driver's compiler: their size,
how they read constants (uniform blocks or storage buffers), precision, subgroup use and
specialisation constants. The scene's shaders are generated in each profile's shape, so a
driver's compile time and code quality show up as they would in the player.

A profile records the player and version it was written for, as the catalog's `writtenFor`
does, and the commit its facts come from.

### Peanuts Native, and Asterwake as a variation

Written from Peanuts Native at `f96bf82` (17 December 2026) and Asterwake at `b780cc9`. Both
replay NVN onto Vulkan with the same engine, and Peanuts detached from Banana Native on
2 December 2026, so Asterwake is the Peanuts profile with Asterwake's differences.

Driver checks (Peanuts' `vka_auto.h`):

- Qualcomm's driver before 512.800 ("old Qualcomm", which includes the Thor's stock
  512.676.53 and K11MCH1's 762, 768 and 777): no pipeline prewarm, vertex input baked into
  pipelines instead of set per draw, no dynamic filter path, depth-only draws write masked
  colour through blend, every descriptor write behind one lock, and depth and stencil
  dynamic state set again at each pass start.
- Any Qualcomm driver: mesh draws through compute, a geometry-shader fill pass, scaled
  vertex formats converted in the shader, and one-lane subgroups for the games that ask.
- Turnip: one pipeline compiled in the background at a time, presents that wait up to 30 ms
  for gates, shuffles through workgroup memory, quad shuffles, no geometry-shader subgroups,
  and a fence per submit with host-signalled timelines on Turnip builds older than Mesa
  commit `e984ef29` (which Peanuts probes for).
- Qualcomm 805 and newer escape every "old Qualcomm" rule.

Submission: Vulkan 1.3; dynamic rendering; every attachment loaded (or cleared) and stored in
the GENERAL layout, never discarded; about 100 short passes and 265 full memory barriers per
frame in heavy scenes; 4,000 to 8,000 draws per frame (BotW's shrines about 3,900, Donkey Kong
Bananza about 8,000); per-draw push descriptors with one large update-after-bind texture set;
about 10 KB of per-draw uniform data written to fresh memory; extended dynamic state 1 and 2;
pipelines fast-linked from graphics pipeline libraries, then optimised in the background;
pipelines compiled in the background by default, with draws skipped until theirs is ready
(five games turn that off); hundreds of occlusion queries per frame inside passes; one
timeline semaphore for every submit, 3 to 9 submits per frame; a separate thread making the
`vkCmd*` calls; FIFO with three images.

Shader shape: SPIR-V like Ryujinx's translator output, which both use: constants read from
storage buffers and a support buffer, full precision, a 64-lane subgroup assumption and two
specialisation constants (depth convention and alpha function), from about 20 KB to 140 KB
of SPIR-V each.

Asterwake differs in the Vulkan extensions Peanuts added (attachment feedback loops,
transform feedback, maintenance5) and in its default driver. The builder confirms the rest
from Asterwake's source.

#### Per-game rules

Peanuts applies rows from each game's `game.tsv` unless the owner set that option for the
game. On the Thor's GPUs, few of them change GPU work:

- DOOM Eternal on the Adreno 740 with Turnip: occlusion queries off and shader preambles off
  (`IR3_SHADER_DEBUG=nopreamble`), which Peanuts measured at 17.7 to 21.8 fps on Turnip
  27.0.0-R2. It also caps the game at 30 fps on the 740 with any driver.
- Trails in the Sky 2nd Chapter on the Adreno 650 with Turnip: presents without a CPU wait.
- Five games turn background pipelines off, so draws wait for their pipeline.
- Three games use one-lane subgroups on Qualcomm, and two turn push descriptors off on old
  Qualcomm.
- Fire Emblem Engage and Xenoblade Chronicles DE flush Turnip's caches after every draw only
  on the Adreno 840, so not on the Thor.

The other driver rows recommend Turnip whenever Qualcomm's driver is in use (13 games,
including Metroid Prime Remastered and Sea of Stars, and Pokémon Legends Z-A for exactly the
stock 512.676.53 on the 740). They don't change how a frame is drawn. The benchmark shows
them as a note on Qualcomm results, together with the games Peanuts' notes say Qualcomm's
driver crashes in or draws wrong, since a benchmark can't see a wrong picture.

Muninn keeps its own table of these rows, keyed by the catalog's game id with the title ID
beside it, and the Peanuts commit they were read from. Turnip debug switches (`TU_DEBUG`, `IR3_SHADER_DEBUG`) go into the visit
process's environment before the driver loads, as Peanuts' launcher does. A rule that caps
the frame rate replaces the owner's target frame rate for that game.

Games differ in engine as well. Sonic X Shadow Generations runs on Hedgehog Engine 2 and Mario
Odyssey on Nintendo's own engine, and the scene doesn't imitate engines. Engine-shaped
variants come only if checking against recorded runs shows the default scene ranks drivers
wrongly for some games.

### Eden Duo

Written from Eden Duo at `124e579` (17 December 2026), a yuzu-lineage emulator that translates
Maxwell shaders to SPIR-V at run time.

Driver checks (`vulkan_device.cpp` and friends): on Qualcomm's driver, scaled vertex formats
are emulated, descriptor aliasing is treated as broken, color-write-enable, 64-bit atomics and
explicit workgroup memory layout are removed, and BCn support is patched through
libadrenotools where the driver lacks it. Turnip gets no timeline semaphore (a fence per
submit and a wait thread instead) and loses geometry-stage subgroups. Occlusion queries and
conditional rendering are off on both.

Submission: classic render passes, attachments loaded or cleared and stored in the GENERAL
layout, a self-dependency for reads inside the pass; on Android, extended dynamic state and
vertex-input dynamic state are off, so cull, depth, stencil, topology and vertex input are
baked into pipelines; pipelines built on first use on two worker threads with the draw
waiting for them (asynchronous shaders off by default), so new pipelines stall frames;
push descriptors through update templates; a submit every 512 draws; turbo held on while
submitting if Eden's Android default enables it (the builder confirms the default).

Shader shape: SPIR-V from Eden's own recompiler, no specialisation constants, one module per
stage, plus the CPU cost of translating each new shader before its pipeline builds.

### Later profiles

Xendroid+, ARMSX3 and aPS3e, Dolphin, Azahar RF, Vita3K+ and hakuX, in that order, each in
its own plan, from the research notes made for this design (Xendroid+ at `6e5400e`, hakuX at
`a7cdb5a`, ARMSX3 at `2833f8ec`, aPS3e at `b5ae1af5`, Dolphin at `2a1bcd93`, Azahar RF at
`9fa3232b`, Vita3K+ at `51565c35`).

### When a profile counts as checked

The maintainer checks a profile on their own Thor, and the profile's data records the result
with the sessions it was checked against. Release builds offer only checked profiles; debug
builds offer every profile and mark the unchecked ones.

A profile is checked against recorded sessions on the same Thor model: for every
driver in a recorded session, the benchmark's change against stock moves the same way as the
recorded change and lands within 10 percentage points of it, on average fps and 1% low. The
first check: the Peanuts profile on Sonic X Shadow Generations must put Turnip T31 well ahead
of stock, as the recorded session did (+21% average, 1% low about doubled, stutters a quarter
of stock's).

A profile that fails is rewritten from the player's source until it passes. The scene's
weight per profile (draws, passes, resolution) may be tuned once against a recorded run on
stock. The other drivers' results are then predictions.

## The scene

One frame of the scene is built like a game's: shadow maps, a geometry pass, lighting,
particles, bloom, tone mapping and a UI pass, along a scripted camera path through Sponza.
The profile decides how that frame is cut up: how many passes, how many draws (meshes split
into the profile's draw sizes), how many pipelines and how big their shaders are, and how
much uniform data each draw writes.

The render resolution is what the player draws for its console on the Thor by default.

The camera path starts in a base area that uses a base set of pipelines. As it moves, new
materials and effects appear at the rate the profile sets, so pipelines are first needed
during the measured part of the first pass, as new areas of a game are.

Muninn Bench downloads the scene from Vulkan-Samples-Assets at commit `e138cf00` the first
time the benchmark runs, checks each file's SHA-256, and keeps it in its
`noBackupFilesDir/scene`.

## Measuring

A visit loads its driver in a fresh process, then runs two passes:

- **First pass:** nothing compiled. The visit starts with an empty pipeline cache and an
  empty driver disk cache. The profile prewarms pipelines where its player does for that
  driver.
- **Steady pass:** the same path again with every pipeline built.

Each pass has a 10-second warm-up and 40 measured seconds. Frames are paced at the target
frame rate the way the player paces them. Muninn reads the frames' present times from
SurfaceFlinger through Shizuku, the same way it records a run. It turns them into average
fps, 1% low and stutters per minute with the recorded-run metric code, using the same target
frame rate. The steady pass gives the average fps and 1% low, and the first pass gives the
stutters. The visit also keeps both passes' numbers and its GPU time per frame from GPU
timestamps, as headroom when two drivers both reach the target.

Muninn samples the GPU clock and temperature from the kgsl files during the measured parts.
A pass where heat held the GPU below its top clock is thrown out and runs again after a
cooldown. Battery and GPU temperatures go with the result.

## Order, sittings and heat

A sitting starts and ends with stock. Between them each ticked driver runs twice in
A B C C B A order, so drift from heat over the sitting falls evenly on every driver. A sitting
holds at most six drivers; more drivers make more sittings. Each driver's result is the mean
of its two visits, and its change is against the mean of its sitting's two stock visits. If
the two stock visits differ by more than 5% in average fps, the sitting is marked unsteady
and the owner is offered a rerun.

The Thor's settings are read before each visit, as Record does before each run, and the
sitting holds while anything moved.

## Results

Results stay in `noBackupFilesDir/bench/results`. The Benchmark screen lists past
benchmarks by player and game. Each shows its drivers ranked by steady-pass average fps, with
1% low and stutters per minute, each with its change against stock, and the notes from the
per-game rules. Nothing is sent.

## Architecture

- **Muninn Bench** (`android/bench`, package `io.github.theprismsystem.muninn.bench`, with a
  `.debug` suffix in debug builds): a second app, signed with Muninn's key and built and
  released beside it, with no launcher entry. It downloads and unpacks packages and the
  scene, and runs load checks and visits. Each visit is an activity in a fresh process that
  shows full screen on the top screen, loads its driver, runs the passes from the work
  description it was given, and exits, so the next visit gets a fresh process. The load check
  is a visit with no passes. It holds nothing of Muninn's: no key, no sessions, no identity.
- **The contract between the apps:** a small Kotlin library module both apps use, holding the
  messages (what to fetch, a work description, load-check results, visit progress and
  results) and their JSON form. Muninn binds to a service in Muninn Bench guarded by a
  signature-level permission, so only an app signed with Muninn's key can reach it, and the
  answers come back over that binding. Visits start by explicit intent.
- **Native renderer** (C++, in Muninn Bench): loads the driver through libadrenotools, reads
  the scene, and draws it as a work description says: passes, draws, pipelines, descriptors,
  barriers, queries, submits, sync and present mode. It knows nothing of players.
  libadrenotools comes in as a git submodule pinned to a commit.
- **Profiles** (Kotlin, in Muninn): driver checks, submission and shader shape as data, and a
  function from a driver's properties, the profile and the game to the work description.
  They're plain Kotlin, so unit tests cover every driver rule.
- **Muninn:** plans sittings, tells Muninn Bench what to fetch and run, records the visit's
  frames through Shizuku, reads the Thor's settings and temperatures, draws the bottom-screen
  panel as `RunService` does, and stores results. Frame timing happens outside the driver's
  process.
- **Catalog and scoring:** the three sources, the families fix, package rules and packages
  per release in `shared`, `scoring`, `catalog` and the site fixtures. Package names in
  sessions touch `shared`, `api`, `scoring`, `site` and the app's Record flow.

## Testing

- Kotlin unit tests for package rules, download and unpack, the load-check result store,
  every driver rule of every profile, per-game rows, the sitting planner, result combination
  and the heat check. Driver properties in tests are hand-written from what the load check
  printed on the Thor.
- TypeScript tests for the catalog schema, package discovery and sessions with and without a
  package.
- The renderer runs with the Khronos validation layer on the emulator during development and
  must report no errors.
- The C++ code is checked with clang-format in the Android lint step, and CodeQL analyses it
  with `build-mode: none`. Kover measures only the Kotlin, so the native code stays outside
  the coverage floor, as `DeviceOnly` code does.
- On the maintainer's Thor: every catalog package's load check, then the Peanuts check above.

## Build order

1. **Driver packages:** the catalog sources and package rules, packages per release, Muninn
   Bench with download, unpack and load check, and the load results listed in Muninn's Debug
   info.
2. **Scene and measuring:** the renderer, the scene download, visits and passes, frame
   capture, heat and clocks, run from Debug info with a plain work description.
3. **Peanuts and Asterwake profiles**, with the per-game rules, and the Sonic check on the
   Thor.
4. **The Benchmark screen:** the flow above, sittings, the bottom-screen panel and local
   results.
5. **Packages in recorded sessions.**
6. **Eden Duo**, then the later profiles one plan each.

## Left to the builder

- The glTF and KTX readers, the scene's exact passes and effects, and how the shader
  generator shapes SPIR-V, within the profiles above.
- The service and intents between the two apps within the contract above, and how a visit's
  frames are paced.
- How heat throttling shows in the kgsl files the app can read, checked on the Thor.
- How each visit starts with empty driver disk caches, checked by a second visit's first pass
  not coming out faster.
- The exact numbers inside the ranges above, from the player sources.
- The Benchmark screen's look, through the impeccable skill and DESIGN.md.
