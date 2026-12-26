# CLAUDE.md

Muninn helps AYN Thor owners pick a custom GPU driver for each emulator and native port.
Owners record head-to-head driver comparisons in the Android app, a nightly job turns
them into scores against the stock driver, and the app and a read-only website show the
rankings. The repository is public.

The design is in `docs/superpowers/specs/2026-12-10-muninn-design.md`. Read it before
changing how runs are recorded, validated or scored.

## Status

Scaffolded from `~/git/new-repo-templating`. The parts land plan by plan; the plans are in
`docs/superpowers/plans/`. Update this file whenever a part of the layout or a check
changes.

| Path       | What                                                                                                                                    | Stack                                 |
| ---------- | --------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------- |
| `android/` | The app: recording, typed entry, browsing results. Muninn Bench, a second app, load-checks driver packages and runs the scene benchmark | Kotlin, Jetpack Compose, Shizuku, C++ |
| `api/`     | Stores signed sessions, serves the hourly check and the export                                                                          | Cloudflare Worker, D1, R2             |
| `scoring/` | Hourly session checks, nightly scoring and the published dataset                                                                        | TypeScript, GitHub Actions            |
| `site/`    | Read-only results website                                                                                                               | Astro, Workers static assets          |
| `shared/`  | Catalog and data schemas used by api, scoring and site                                                                                  | TypeScript, Zod                       |
| `catalog/` | Emulators, drivers, games and Thor models, as reviewed data files                                                                       | JSON                                  |

The root is a pnpm workspace that holds shared tooling only. Run `pnpm install` first.
`scripts/check-base.sh all` runs the checks every part shares.

Each part has a check script with one step per CI job; `all` runs every step:

| Part       | Script                     | Steps (CI job is `<part>-<step>`)      |
| ---------- | -------------------------- | -------------------------------------- |
| `shared/`  | `scripts/check-shared.sh`  | `lint`, `typecheck`, `test`, `quality` |
| `android/` | `scripts/check-android.sh` | `lint`, `test`, `build`                |
| `scoring/` | `scripts/check-scoring.sh` | `lint`, `typecheck`, `test`, `quality` |
| `api/`     | `scripts/check-api.sh`     | `lint`, `typecheck`, `test`, `quality` |
| `site/`    | `scripts/check-site.sh`    | `lint`, `typecheck`, `test`, `quality` |

The TypeScript steps live in `scripts/lib/typescript-steps.sh`. `api/` tests run in the
Workers runtime through `@cloudflare/vitest-plugin`. The Android steps need JDK 17 and `ANDROID_HOME`;
Gradle comes from the wrapper in `android/`. Muninn Bench's native code also needs NDK
30.0.16248370 and CMake 3.31.6, which Gradle installs, and libadrenotools, a git submodule:
run `git submodule update --init --recursive` after cloning. A new part adds its jobs to
`.github/repo-standards.json`, and a Codecov flag in `codecov.yml` whose two `after_n_builds`
counts go up by one, since Codecov waits for every part's upload.

`scoring/` turns an export of stored sessions into the published dataset. Run it with
`pnpm --filter @muninn/scoring score <command>`: `releases` lists driver releases on
GitHub, each with the driver packages the catalog's package rules keep, plus any release that
`--published` (a catalog.json the site published) lists and GitHub no longer does. `build`
writes `dataset.json`, `sessions.json`, `runs.csv` and `catalog.json`, leaving out any run
whose release isn't in `--releases`, and then fails if it left one out. `games` builds a games list from a No-Intro or Redump DAT (`--dat`), a GameTDB
database (`--gametdb`) or IGDB (`--igdb <platform id>`, which reads `IGDB_CLIENT_ID` and
`IGDB_CLIENT_SECRET` from the environment). It also needs `--source`, which the games file
records as where its titles came from, and `--out`. Paths are relative to `scoring/`, so pass absolute ones. The scoring
settings are in `scoring/config.json`.

`requests` counts the held sessions in apps the catalog lacks (`--export`, `--catalog`,
`--releases` and `--out`), and `propose` opens the pull request that asks for them (`--requests`
and `--catalog`, plus `GITHUB_TOKEN`, which `nightly.yml` passes in, and the variables GitHub
Actions sets). It opens nothing while one of its earlier pull requests is still open.

The same CLI talks to the API. `intake` checks the sessions waiting in R2 against the
rules and the hold check (`MUNINN_EXPORT_TOKEN` and `MUNINN_INTAKE_TOKEN`, plus
`--catalog`, `--config` and `--published`, whose releases are the only ones a custom run may
name), then prints the Worker's errors and budget-refused uploads of
the last week, and fails when an upload was refused in the last day. `export` writes the run export the nightly job scores
(`MUNINN_EXPORT_TOKEN`). The moderation commands take `MUNINN_ADMIN_TOKEN`: `held` lists
held sessions, `approve` and `hide-session` take `--session <id>`, and `hide-device` and
`show-device` take `--device <pseudonym>`. All of them take `--api <url>`.

`site/` is the results website: static HTML with no client JavaScript. Build it with
`pnpm --filter @muninn/site build`, which reads `dataset.json` and `catalog.json` from
`MUNINN_DATA_DIR` (an absolute path), or from `site/fixtures/sample` when that isn't set,
and writes `site/dist`. Pages built from the sample carry a "Sample data" tag. `pnpm
--filter @muninn/site dev` serves it while you edit. Its test step builds the site from
the sample and from the empty dataset in `site/fixtures/empty`. `site/public/_headers` gives every page a
Content-Security-Policy that allows no script, and the build writes `_redirects`, which sends
`/adreno-740/` to `/` and each console's address to its games.

`/<group>/<console>/games/` lists a console's games, and each game under it has a page that
compares the players that have it. The app shows the same comparison: X on the consoles screen
or on a player's game. `site/src/lib/compare.ts` and the app's `results/CompareView.kt` hold the
same rules and wording, so change them together. Catalog validation refuses a player with the id
`games`, since that address is taken. It also refuses the id `other`, which stands for an app
the catalog lacks, and driver steps, or a version for them, that start with `TODO`. Each
player's fastest run comes from `scoring/src/top-run.ts`, among the drivers ranked for the game. Every published file shows a session
through `scoring/src/public-session.ts`, which keeps only the phone text that
`shared/src/runs/settings.ts` recognizes and publishes null for the rest.

The site's tests write what its format, names, compare, view and graph modules make of the
sample to `shared/fixtures/golden`, and shared's score tests write `run-score.json` there. The
app's `GoldenTest` and `SessionSummaryTest` read them and fail when a port gives anything else.
After changing one of those modules on purpose, run
`pnpm --filter @muninn/site exec vitest run -u` (or the same in `shared`) to write the files
again, then change the app to match. Prettier skips the folder, since the tests compare the
files byte for byte.

`android/` is the app. It downloads `dataset.json` and `catalog.json` from the site's
`/data/` path, keeps them in `noBackupFilesDir/results` and shows them from there, so the
results work offline; it asks again on launch and from Data > Check now. Debug builds
also read `site/fixtures/sample` in place as assets and open on it, and the Data screen
switches between Sample and Live. Release builds carry no sample. Debug builds also have
Data > Debug info, which lists what the app reads from the device and the catalog: the
chip and what Muninn made of it, the displays, each catalog player and whether it's
installed, every launchable app's package name, the sessions sent or waiting, and the Thor's
settings with where each value came from. Its Your games section lists each title the picked
player has run and the catalog game it matched. Its
Frame capture section says whether Shizuku is ready, and for each installed catalog player,
the layer it draws to and its frame rate over 2 seconds. In debug builds, `adb shell setprop
debug.muninn.probe <package>` adds any app to the probe. Copy and Share give the whole
report as plain text. Build it with `./gradlew assembleDebug` in `android/`.

Muninn Bench (`android/bench`) is a second app that runs driver code, so a custom driver never
loads into Muninn. Muninn binds its `BenchService`, which only an app holding the signature
permission `io.github.theprismsystem.muninn.permission.BENCH` (`.debug` in debug builds) can
reach. The two apps exchange JSON messages defined in the `:bench-contract` library. Asked for a
check, Muninn Bench loads the phone's own driver first. Then for each package it downloads the
zip into its `noBackupFilesDir/drivers`, checks GitHub's SHA-256, unpacks it and loads it through
libadrenotools. Each load runs in a `:visit` process that ends after one check. In Debug info,
the Driver packages section shows Muninn Bench's version and each driver's state, and Check
drivers asks it to check the newest release's packages from each source for the Thor's GPU. On
the emulator only the stock driver loads; every package fails with "custom drivers load only on
an arm64 Adreno phone" and nothing downloads. Build it with `./gradlew :bench:assembleDebug` in
`android/` and install it next to Muninn.

For the scene benchmark, Muninn Bench downloads Sponza (27 files, about 22 MB, from a pinned
commit of KhronosGroup/Vulkan-Samples-Assets) into `noBackupFilesDir/scene` and checks each
file's size and SHA-256. Each visit runs one driver in a fresh `:visit` process. `VisitActivity`
empties the driver's caches, loads the scene and draws it along a fixed camera path in two
passes, each a 10-second warm-up followed by a 40-second measured window. The first pass builds
each material pipeline the first time a draw needs it, and the steady pass flies the same path
again. The C++ renderer in `android/bench/src/main/cpp` draws a shadow map, a G-buffer,
lighting, particles, bloom, tone mapping and a HUD, sized by the work description Muninn sends
with each visit. Muninn measures each pass from outside the visit: it records the visit's layer
through Shizuku and samples the GPU's clock, temperature and thermal level. It reports the
steady pass's average fps, 1% low and GPU time, the first pass's stutters a minute and
pipelines built, and the clock range over both passes. `benchmark/SceneRun` measures one visit,
and `recording/BenchmarkService` is the foreground service that runs them. In Debug info,
Benchmark runs the phone's own driver, every package that loaded in the last check, then the
phone's own driver again, and the Scene benchmark section follows each visit. Muninn needs
Android's permission to draw over other apps to start each visit from the background.

Player profiles are in `profile/`. A profile reads one player's source at one commit and
describes how it draws as work descriptions, in Muninn's own words and with none of the player's
code. Peanuts Native's is the first. `PeanutsDriver` reads each driver as Peanuts sees it, from
what Check drivers learned, and `PeanutsProfile` turns that into the frame Peanuts draws: dynamic
rendering in GENERAL layouts, translated shaders, pipelines linked from libraries and rebuilt on
background threads, dynamic state, push descriptors or a set per draw, an update-after-bind
texture set, occlusion queries, a timeline, a recording thread and a present copy.
`PeanutsGames` holds Peanuts' per-game rows that change how it draws on the Thor, read from each
game's `game.tsv`. A row that suggests Turnip becomes a note, since the owner picks the drivers.
Benchmark draws the profile for the player and game picked in Record, and the plain frame when
no player is picked or the picked one has no profile. The Scene benchmark section shows a
Profile line (the player's release, the commit the profile was written from, and "not checked
yet" until the maintainer has compared its results with recorded sessions), a Game line and any
Note. In debug builds, `adb push` a `bench-work.json` holding a JSON object of work description
fields into Muninn's `files` folder under `/sdcard/Android/data`. Every visit then takes those
fields in place of the profile's, and the Work override line names the file.

In the renderer, `pass_target.cpp` begins and ends each pass with a render pass or with dynamic
rendering, `shader_shape.h` and `shaders.cpp` size and seed the translated shaders,
`pipeline_bank.cpp` builds pipelines from libraries and on background threads,
`draw_recorder.cpp` and `state_filter.h` set each draw's dynamic state, `geometry.cpp` records
the G-buffer draws with their descriptors and queries, and `submission.cpp` submits on fences or
a timeline, from a recording thread, and presents from a present thread.

On the emulator, gfxstream decodes the scene's ASTC textures with SwiftShader, so loading takes
over a minute. That's longer than the renderer's waits (`kWaitNs` in `renderer.cpp`) and
`SceneRun`'s 90-second wait for each signal, so raise both locally to try a visit there, and
expect about 1 fps. gfxstream reports Vulkan 1.3 but offers no dynamic rendering,
synchronization2, push descriptors, dynamic vertex input or pipeline libraries. Its dynamic state
draws nothing, its timeline waits can return before the value is reached, and a texture set at
its own limit takes 1.2 GB on the host. The last two crash the emulator. So the Peanuts profile
runs there only with an override such as
`{"renderApi":"RENDER_PASS","generalLayouts":false,"postPasses":0,"barriersPerFrame":0,"bindlessTextureSlots":4096,"sync":"FENCE","dynamicState":false,"resetDepthStencilPerPass":false,"presentCopy":false,"width":640,"height":360,"pipelines":8,"basePipelines":4,"shaderKilobytesMax":20,"geometryPasses":2}`,
and the parts it turns off are checked on the Thor. `scripts/validation-layer.sh` copies Khronos's Vulkan validation layer into Muninn
Bench's debug build; the layer stays out of git. With `adb shell setprop
debug.muninn.validation 1`, visits on the phone's own driver run with it and log its messages
under the `MuninnBench` tag.

A session in an app the catalog lacks has the player `other` and an `app` with the package, the
name and the driver libraries. The hourly check holds it. When a catalog player has the package,
the next check makes it that player's session and accepts or holds it as usual. If the player
doesn't run the console or can't load the drivers, the session stays held and the run's log says
why. `nightly.yml` ends by counting these requests, and its second job opens one pull request
from a `bot/players-` branch with a draft catalog entry for each app, 20 at most. The text names
each package in a `<!-- package: ... -->` line, and the job never asks again for a package that
an earlier pull request named, merged or closed. It needs "Allow GitHub Actions to create and
approve pull requests" turned on in the repository's Actions settings.

The Record tab runs sessions against the live catalog, and checks for a newer one each time
Muninn starts, even while the results show the sample: the owner picks a player, a game and the
drivers, switches each driver in the player, and either records it or types in what the player's
own overlay showed. While nothing is typed, the game picker starts with the owner's games in
Peanuts Native, Asterwake, Banana Native or Cemu: the games each of the first three has started,
newest first, or the games in Cemu's library. Muninn reads them through Shizuku from the
player's files folder: the readiness report each of the first three writes for every game it
starts, and Cemu's title cache. It matches them to the catalog by name and never sends the list.
Recording needs Shizuku running with Muninn allowed, and Android's permission to draw over other
apps; Record says which is missing and offers a typed session meanwhile. The app signs each
session and keeps it in an outbox under `noBackupFilesDir/submit` until the API has it. Debug
builds send to staging, release builds to production. A session in progress lives in
`noBackupFilesDir/session`, so it survives the app closing.

The player list ends with Other app: the installed apps whose APKs, splits included, hold
libadrenotools' `libhook_impl.so` or `libmain_hook.so` and that no catalog player covers.
`device/DriverApps.kt` finds them. `Catalog.withApp` adds the picked one as the player `other`,
so Record reads `SessionState.catalog` and treats it like any player.

Android sends the controller to whichever screen was touched last. When that's the bottom
screen, Muninn's bottom-screen window takes the keys and hands each one to the top screen's
window callback, so the controller keeps driving Muninn and never reaches the app behind it.

Record reads the Thor's performance mode, fan setting and custom fan speed (AYN's
`performance_mode`, `fan_mode` and `fan_speed` system settings) and the CPU and GPU clock
caps, and the session keeps what it read at Start. Before each run it reads them again and
holds the run until anything that moved is set back. A setting read at Start that Muninn
can't read any more also holds the run, until the owner presses Run anyway; that lasts until
the run is saved. `RunRecorder` reads them once more as the capture starts and ends, and a
run where one moved has to be recorded again. Settings the owner picked because Muninn
couldn't read them never hold a run. Muninn reads the settings directly, else through the
Shizuku shell. The caps come from ClusterTune's API (`content://com.aure.clustertune.api`)
once the owner presses Use ClusterTune and allows Muninn in ClusterTune's prompt. Muninn
never calls it before that, or after ClusterTune is reinstalled, because a call without
access opens the prompt over whatever is on screen. A call that fails keeps the grant; only
ClusterTune's own answer changes it. Without ClusterTune the caps come from the cpufreq and
kgsl files the shell can read. Those move with heat, so only ClusterTune's caps count as an
underclock or hold a run. On the Thor the shell can't read the first cluster's cap.

Frame capture is in `capture/`. A Shizuku user service runs as the shell user and runs only
what `allowedCommand` in `capture/ShellCommand.kt` accepts: `dumpsys SurfaceFlinger --list`,
`dumpsys SurfaceFlinger --latency <layer>`, `settings get system` for AYN's three settings, `ls`
of the cpufreq folder, `cat` of each policy's `scaling_max_freq` and `cpuinfo_max_freq` and of
kgsl's `max_gpuclk` and `gpu_available_frequencies` (the caps and their stock maxima), `cat` of
the GPU's clock, temperature and thermal level (kgsl's `gpuclk`, `temp` and
`thermal_pwrlevel`), and, for the four players with game lists, `ls -t` of their files folder
under `/storage/self/primary/Android/data` and `cat` of a readiness report or Cemu's
`title_list_cache.xml`. The code
that reads their output is plain Kotlin, tested with a fake shell and with real emulator
output saved in `android/app/src/test/resources/surfaceflinger`. `RunRecorder` runs one
recorded run: it finds the player's layer, waits out the 30-second warm-up and records the
minute. `recording/RunService` is the foreground service that keeps it going while the game is
in front. It draws the bar on the top screen (Start warm-up, the clock, Stop) and the live
panel on the bottom screen, and hides both while Muninn's activity is started. The bar opens
top left until the owner drags it elsewhere, then opens where they left it for that player.
When the capture ends, Muninn comes back to the top screen and asks how the run looked, or,
when the capture missed part of the minute, offers to record it again or mark it crashed.
Android holds an overlay that lets touches through to 80% opacity, so the bottom screen shows
faintly under the panel.

To try a session on the emulator, start it with `-memory 8192` and run `adb shell setprop
debug.muninn.soc SM8550`: debug builds then read the chip as a Thor Base's. The player has
to be installed, so build a stub APK with `aapt2` (a manifest with the player's package from
the catalog, a launcher activity and a `versionName`), sign it with `apksigner` and the debug
keystore, and install it. For Other app, use a package the catalog lacks and add an empty
`lib/x86_64/libhook_impl.so` to the APK. `adb shell dumpsys battery set temp 361` fakes a warm battery for the
cooldown, and `adb shell dumpsys battery reset` undoes it. `adb shell settings put system
performance_mode 2` (or `fan_mode 6` and `fan_speed 55`) sets what Muninn reads as the Thor's
settings, and Android lets the app read them directly there.

For layout checks there is a `muninn-thor` emulator: a 1920x1080 top screen at 320 dpi and
a 1240x1080 second display for the bottom screen. Start it headless on a free port, for
example `$ANDROID_HOME/emulator/emulator -avd muninn-thor -no-window -no-audio -no-snapshot
-gpu swiftshader_indirect -port 5600`, and set `ANDROID_SERIAL=emulator-5600`. `adb exec-out
screencap -p` captures the top screen. The second display is virtual, so capture it with
`adb emu screenrecord screenshot <dir> --display 1`. `adb emu multidisplay del 1` removes it
to check the one-display path, and `adb emu multidisplay add 1 1240 1080 320 1739` puts it
back.

Shizuku runs on the emulator too: install the APK from its GitHub release, then start its
server with `adb shell "$(adb shell pm path moe.shizuku.privileged.api | sed
's/package://;s/base.apk//' | tr -d '\r')lib/x86_64/libshizuku.so"`. The camera preview
draws continuously, so it stands in for a game. Open the camera on the top screen, start
Muninn on the second display with `adb shell am start --display 2 -n
io.github.theprismsystem.muninn.debug/io.github.theprismsystem.muninn.MainActivity`
(Android numbers that display 2; the emulator console calls it 1), run `adb shell setprop
debug.muninn.probe com.android.camera2`, and Debug info captures the camera's frames.
Muninn started on the second display shows no bottom panel, since a Presentation can't use
the built-in display.

To record a session on the emulator, set up the session as above, allow the overlays with `adb
shell appops set io.github.theprismsystem.muninn.debug SYSTEM_ALERT_WINDOW allow` (Android's
own setting opens on the list of every app), and run `adb shell setprop debug.muninn.player
com.android.camera2`: debug builds then open and record the camera in place of the session's
player. To see Your games there, install a stub with Peanuts Native's package and write
`readiness-<16 hex>.txt` files with a `Game: <title> <title id> (start-up check)` line into
`/sdcard/Android/data/dev.nxnative.android.peanuts/files`; the newest file lists first. uiautomator doesn't list the bar, so find it in a screenshot to tap it. Capturing a
real game, and the real bottom screen, still need the maintainer's Thor.

`api/` is the Worker; `api/README.md` lists its endpoints, rules and error codes.
`.github/workflows/api-deploy.yml` deploys staging, then production, on pushes to
`main`. `intake.yml` runs `score intake` hourly against each environment, and
`nightly.yml` exports and scores the sessions, builds the site from the new dataset and
publishes both to the `muninn-thor` Worker, which serves `site/dist` as static files
(`site/wrangler.jsonc`). Both read the site's live `catalog.json` first with
`scripts/published-catalog.sh`. When the build leaves a run out, nightly still publishes and
its `left-out` job fails. Each GitHub environment holds its `MUNINN_API_URL` and tokens,
and every workflow skips until the repository variable `CLOUDFLARE_ACCOUNT_ID` is set.

Pushing a tag such as `v0.1.0-alpha.1` on a commit that's on main builds a release.
`release.yml` reads the version with `scripts/release-version.sh`, checks that
`android/release-certificate.sha256` holds 64 lowercase hex digits, and builds Muninn, but not
Muninn Bench, in a job that has no secrets. A second job, in the `release` environment that only `v*` tags
can deploy to, signs the APK with the key from that environment's secrets and never runs Gradle. It stops unless the APK's certificate matches that
file, then attaches the APK and its checksum to a GitHub Release, marked as a prerelease for
alpha, beta and rc versions. The tag ruleset keeps a `v*` tag from being moved or deleted, so
a release that needs a fix takes the next tag.

## Tracking work

Work is tracked with beans: one markdown file per item in `.beans/`. `beans roadmap` shows the
milestones and epics, and `beans list --ready` lists what can start now. The Initial alpha
release milestone holds what ships first. Everything else sits under the Backlog epic,
including minor findings deferred from reviews. Update a bean's checklist and status in the
same commit as its work, and give each newly deferred finding its own bean in the backlog.

## Writing and design

- Run all prose through the humanizer skill before it lands: README, docs, specs, app
  and site copy, PR descriptions.
- Do all visual and interface design through the impeccable skill.

<important if="you are setting up CI, linting, coverage or repository settings">

## Repo standards

- The repo follows `~/git/new-repo-templating` and its `docs/standards.md`: changes
  through pull requests only, signed commits, merge commits, required checks, actions
  pinned to SHAs, Renovate for every update, CodeQL and Scorecard.
- Each part (`android`, `api`, `scoring`, `shared`, `site`) has its own check script and CI
  job, and each is a required check.
- Coverage floor is 80% for each part, uploaded to Codecov under its own flag.
- The template has no Android addon. Write the Android checks in the same style as the
  template's addons: one `scripts/check-android.sh` with a step per CI job.

</important>

<important if="you are handling submissions, device identity or the published dataset">

## Data rules

- Never commit or host driver binaries, game files, ROMs, BIOS files or keys. The
  catalog holds names and links only.
- Store device identifiers only as a keyed hash. Never log or publish a raw device ID.
- The server is the authority on validation. The app validates too, but only to give
  the user early feedback.

</important>

<important if="you are testing frame capture, Shizuku or driver behavior">

## Testing on a device

- Frame capture through Shizuku needs a device or the emulator with Shizuku started over
  adb. Keep it behind an interface so unit tests use a fake. The emulator can only
  capture its camera preview, so ask the maintainer to check real games on their Thor,
  which starts Shizuku at boot.
- The app can't change another app's driver. Each emulator picks its driver in its own
  settings, and the user switches it there.

</important>
