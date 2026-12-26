# Muninn design

## Why

The AYN Thor can load about eight community-built GPU drivers, and more keep appearing,
but nobody publishes numbers on which driver works best in which emulator or native
port. Owners pick by rumor. Muninn collects driver comparisons from Thor owners, scores
each driver against the stock driver, and shows which one to use for each player and
game.

Muninn is an Android app plus a read-only website. The app records comparisons and
shows results. The website shows the same results to anyone with a link, so a driver
question on Reddit or Discord can be answered with a URL.

## Terms

- **Player:** anything that runs a game. It's either an emulator (Eden Duo, NetherSX2,
  Dolphin) or a native port, and the app tags each one with which it is. A native port
  (Peanuts Native, Asterwake, Banana Native, Pocket Native) rebuilds a dump of a game the
  owner has, so the game's own code runs on the Thor's CPU with no emulated console. Each
  one runs many of its console's games.
- **Console:** the system a game was made for. Browsing goes console first, then the
  players for that console. A player that runs several consoles, such as Dolphin for
  GameCube and Wii, is listed under each one and shows results for that console's games.
- **Stock:** the Thor's built-in driver. Every score is relative to it.
- **Driver:** a GitHub repository plus one of its releases.
- **Session:** one head-to-head comparison of two or more drivers.

## Goals

- Record head-to-head driver comparisons in any player, with the app measuring frame
  times through Shizuku.
- Accept typed-in results too, marked unverified and weighted lower than recorded runs.
- For each Thor GPU group, console and player, rank the drivers against stock and
  recommend one. Let people pick a single game to see the same comparison for that
  game.
- Publish the full dataset every night under CC BY 4.0. The code is MIT.
- Launch with the maintainer's own results for the combinations they have tested.
- Hold the repository to the standard in `~/git/new-repo-templating` from the first
  commit. The repo is public.

## Non-goals for v1

- The built-in benchmark. It gets its own design after v1 ships (see the last section).
- Devices other than the Thor. The schema stores the device model and GPU, so the Odin 2,
  which has the same chip, can be added later.
- Accounts or sign-in.
- Hosting drivers or game files. Muninn links to a driver's GitHub release page.
- The Play Store. v1 ships signed APKs on GitHub Releases, which Obtainium can track.

## Anti-goals

The project has failed, even if everything runs, if:

- a few bad submissions can move a recommendation,
- it recommends a driver that breaks the game,
- people can't see how a score was calculated or check it against the raw data,
- it collects anything that identifies a person.

## Constraints

- Without root, an app can't change another app's driver or read its settings. The user
  switches drivers inside each player, and the app tells them how.
- Reading another app's frame timings needs shell-level access, which Shizuku provides.
  Android's SurfaceFlinger reports the frame timestamps for each on-screen layer.
- Players load custom drivers through libadrenotools. A driver is a zip
  with the driver library and a `meta.json` that names it. Eden Duo, Azahar and
  Peanuts Native all load drivers this way.
- Drivers change how a player behaves, not only how fast it runs. Eden Duo picks
  different code paths for Turnip and for Qualcomm's own driver. Peanuts Native keeps a
  list of builds known to draw broken, such as Turnip 27.0.0-R3 on Adreno 7xx.
- Custom drivers only apply to Vulkan. Azahar, PPSSPP, NetherSX2 and others can also
  render with OpenGL, where the driver choice does nothing.
- Thor models: Base, Pro and Max use the Snapdragon 8 Gen 2 (Adreno 740) with 8, 12 and
  16 GB of RAM. The Lite uses the Snapdragon 865 (Adreno 650) with 8 GB. The top screen
  runs at up to 120 Hz and the bottom screen at 60 Hz.
- Peanuts Native and Eden Duo fetch drivers from the same GitHub release repositories:
  MrPurple666/purple-turnip, K11MCH1/AdrenoToolsDrivers,
  whitebelyash/AdrenoToolsDrivers, Weab-chan/freedreno_turnip-CI,
  eden-emulator/GameHub-8Elite-Drivers, StevenMXZ/Adreno-Tools-Drivers and
  Balemuni/Balemunis-Aurora. Recompa adds faux123/turnip-faux123-driver,
  v3kt0r-87/Mesa-Turnip-Builder and AlexSanz0902/turnip-sd865-z, and the catalog lists all
  ten.

## Approaches considered

### Backend

| Option                                                                                                                                       | Trade-off                                                                                                                                                                                    |
| -------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Cloudflare: a Worker takes submissions into D1, a nightly GitHub Action scores and publishes, the site is static files on Cloudflare Workers | All TypeScript on one platform, and the free tier doesn't pause. The free plan caps a request at 10 ms of CPU, which signature checks should fit. The paid plan is $5 a month if they don't. |
| Supabase: an Edge Function into Postgres                                                                                                     | Real Postgres and a dashboard for moderation. Free projects pause after a week without activity, and the site needs separate hosting.                                                        |
| GitHub only: submissions saved as files in a data repo                                                                                       | Every result is versioned in git. It still needs a server to hold the GitHub token, and git is a poor database once runs number in the thousands.                                            |

The maintainer chose Cloudflare. Checking a 12-run recorded session in the Worker then
took about 40 ms of CPU, four times the free plan's limit, so the Worker only checks who
sent a session and stores it. An hourly GitHub Action, which has no CPU limit, runs the
other checks (see Architecture).

### Website

| Option                                            | Trade-off                                                                                                                  |
| ------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| Astro, static pages with React islands for charts | Each player and game page is real HTML with its own link preview. Most of the template's TypeScript tooling carries over.  |
| Vite + React from the template as is              | No scaffolding work. A single-page app gives every shared link the same generic preview unless a pre-render step is added. |
| Rust + WebAssembly                                | No gain. The site shows precomputed numbers, and the template has no Rust tooling.                                         |

The maintainer chose Astro. The pages are static HTML with no client JavaScript: each
delta graph is drawn when the site is built, and the driver switch works with form
controls and CSS.

### Who can submit

Sign-in was considered and dropped. Submissions are tied to a device instead (see
"Identity and abuse").

### Where runs are recorded

Runs recorded anywhere in a game are too noisy, because a menu and a boss fight differ
by more than drivers do. Curated spots for each game would need constant upkeep. The
maintainer chose head-to-head sessions: one person, one spot of their choosing, two or
more drivers back to back.

## The recording session

1. Pick the console, the player and the game. The app detects the Thor model from the GPU
   and RAM it reports. When the player keeps a list of the owner's games, the game choice
   starts with those games. Peanuts Native, Asterwake and Banana Native write a report for
   each game they start, and Cemu keeps a cache of the games in its library. The app reads
   these through the Shizuku service and matches each title to the catalog by name. The
   list is never sent with a session. A player that isn't listed can be recorded too: the
   app offers the installed apps whose APKs hold libadrenotools' loader (`libhook_impl.so`
   or `libmain_hook.so`), and the owner picks one and the console it runs. An app that loads
   drivers another way isn't offered, and has to be asked for on GitHub.
2. Pick the renderer. If it's OpenGL, the app explains that custom drivers don't apply
   and stops there.
3. Pick two or more drivers from the catalog. Stock doesn't have to be one of them.
4. Set the target frame rate: 30, 60 or another value, defaulting to the game's catalog
   entry if it has one.
5. The app reads the Thor's performance mode, fan setting (with its speed when the fan is
   set to custom) and the CPU and GPU clock caps, and records them. The owner picks the
   performance mode or fan setting only when the app can't read it. What the app read stays
   fixed for the session: before each run it reads again, and if a value has changed, it
   asks the owner to set it back before the run can start.
6. The app shuffles the driver order. For each driver:
   - The app shows how to switch to it in that player. The user switches, relaunches
     the game and returns to their spot.
   - The user starts the run from a floating overlay. A 30-second warm-up comes first,
     because switching drivers clears the shader cache, and the first pass would
     otherwise penalize whichever driver came second.
   - The app captures 60 seconds of frame timings while the user keeps playing in the
     same area.
   - The user answers one question: no problems, minor glitches, major glitches, or
     crashed.
   - Before the next driver, the app waits until the device has cooled to within 1 °C of
     its temperature at the start of the session.
7. The app signs the session and submits it.

Settings such as resolution scale aren't recorded. Every driver in a session runs with
the same settings, and the score compares drivers inside a session, so the settings
cancel out.

### Typed entry

Typed sessions follow the same steps, except that the user types the average FPS, and
optionally the 1% low, for each driver instead of recording. They are signed with the same
device key as recorded sessions, labeled unverified, and count half as much in scoring.

### What a run stores

Device key, Thor model, GPU, Android build, console, player and version, renderer, game,
driver (repository and release, or stock with its reported driver version), target
frame rate, performance mode, fan setting and custom fan speed, the CPU and GPU clock caps,
start and end temperature, for an app the catalog lacks its package, name and driver
libraries, the raw frame timestamps for recorded runs, the derived metrics,
the glitch answer, and whether the run was recorded or typed. The frame timestamps are kept
compressed in a private R2 bucket, one file per session, and never published. Everything
else is in D1.

The clock caps hold each CPU cluster's and the GPU's maximum next to its stock maximum, and
the tuning app's profile when one set them. The app reads them from ClusterTune once the
owner lets Muninn use ClusterTune's API, and otherwise reads what Android lets the shell
user read through Shizuku. A cap it can't read stays unknown. The profile is the name
ClusterTune gives a profile it ships, or "Custom" for one the owner made, since Muninn
publishes it and the owner typed that name. Under ClusterTune's Stock profile the caps are
the stock maxima, whatever the clocks read at the moment. When ClusterTune says it can't
apply a profile, the app reads the files instead. The files the shell reads also move with
heat and with the performance mode, so only caps from a tuning app count as an underclock,
and only those hold a run when they change. Scores don't separate underclocked sessions yet:
every run in a session has the same caps, so they cancel out like the other settings. The
published data carries the caps so that a later version can tell them apart.

## Validation

The server is the authority. The app checks the same rules early so people can fix
mistakes before submitting. The Worker checks the signature, the device and the daily
limit when a session arrives. The hourly check runs the rules below, and a session is
pending until it has.

- No frame rate above the panel's refresh rate (120 Hz on the top screen).
- The 1% low can't exceed the average.
- Zero FPS is rejected unless the run is marked crashed.
- A recorded run must cover 60 seconds, and its frame count must match its duration.
- A session needs at least two drivers on the same game, device and renderer.
- A session is held for review, not rejected, when its ratio between two drivers is more
  than three times, or less than a third of, the current median ratio for that game and
  driver pair. Absolute FPS isn't compared, because settings aren't recorded. Held
  sessions stay out of scoring until the maintainer approves them with the same script
  that hides data.
- A session in an app the catalog lacks has the player id `other` and is held, whatever its
  numbers. It can't be approved. Once a catalog player has the app's package, the next hourly
  check makes it that player's session and accepts or holds it by the rule above. It stays
  held when that player doesn't run its console.
- Each device can submit at most 20 sessions a day.

## Identity and abuse

- The device key is a keyed hash (HMAC with a server-side secret) of the Android ID our
  app sees. That ID is unique to the app's signing key and the device, survives
  reinstalls, and resets on a factory reset. The raw ID is never stored, logged or
  published.
- At first launch the app creates an EC P-256 signing key in the Thor's hardware keystore
  and registers its public key with the device key. Every later submission is signed
  with that key, and the server rejects a submission whose signature doesn't match the
  key registered for its device. The private key never leaves the Thor.
- The Thor can't attest keys. On the maintainer's Thor (Android 13, security patch
  2024-01-01), attestation failed in the trusted environment with KeyMint error -67 and
  in StrongBox with vendor error -10003, while plain hardware keys worked. So the server
  can't prove a submission came from Muninn's own app, and a modified app or a script
  could submit. The limits below and the scoring rules (three devices per result,
  per-device medians, held outliers) carry the defense instead.
- Each IP address can register at most 3 new devices a day. The Worker counts
  registrations under a keyed hash of the IP and keeps the count for 24 hours only.
- Each network (an IPv4 address, or an IPv6 /64) can make 30 requests a minute to the
  endpoints that take no token, counted by Cloudflare's rate limiter under the same keyed
  hash. The token endpoints aren't counted, since the hourly check calls them in bursts.
- Rooted Thors and Thors with an unlocked bootloader can submit, and their results count
  normally. Without attestation there's no reliable boot state to read, so the dataset
  doesn't mark them.
- Debug builds submit to a staging Worker and database, set by build configuration.
  Production can't tell a fork or a debug build from a release, so this keeps test data
  apart and isn't a security boundary.
- The maintainer can hide a device or a single session with a script in the repo. Hidden
  data is left out of scoring and the dataset.

## Scoring

The hourly check computes each run's metrics (step 1) from its frame timestamps and
stores them. A script that recomputes the stored metrics from the raw files in R2 when
step 1 changes isn't built yet (muninn-mebt). The nightly job recalculates everything after
step 1 from the stored metrics.

1. **Run metrics.** From the frame timestamps, compute average FPS and the 1% low.
   Compute the 1% low over fixed slices of time, not over raw frames, so fast stretches
   aren't over-counted. Also count stutters: frames that take more than twice the target
   frame time.
2. **Run score.** Divide both the average and the 1% low by the target frame rate and cap
   each at 1, since running faster than full speed doesn't help. Combine the two with a
   weighted harmonic mean, so a driver with a high average and bad lows scores lower
   than a smooth one. The weights start at 0.5 each and live in the scoring config.
3. **Within a session.** For each pair of drivers, take the log of the ratio of their run
   scores.
4. **Across devices.** For each Thor GPU group, player, game and driver pair, take each
   device's median log ratio, then the weighted median across devices. Each device gets
   one vote, so a busy device counts no more than a quiet one. A device's weight is the
   average weight of its runs for that combination: 1 for recorded, 0.5 for typed,
   halving every 90 days.
5. **Against stock.** Fit each driver's log score relative to stock with a weighted
   least-squares fit over all the pair medians for that game. This connects drivers that
   were never tested directly against stock.
6. **General score.** For a player on one console, take the geometric mean of a
   driver's per-game scores across the games that have enough data.
7. **Glitch flags.** A driver is flagged for a game when two devices, or the maintainer,
   report major glitches or a crash with it. A flag counts against a driver no matter how
   fast it is. Minor glitches show as a note.
8. **Recommendation.** The recommended driver for a player is the one with the highest
   general score that isn't flagged in any game, as long as it beats stock by at least
   3%. A flag counts even in a game short of three devices, so a driver that breaks a
   game is never recommended. Below that margin the answer is "Stock is fine here". When
   no custom driver has enough data yet, there's no answer. The margin lives in the
   scoring config. Flagged drivers are still listed, with their flags.
9. **Top run.** For each player and game, the dataset also carries the fastest single run
   that finished without major glitches, with its driver and the Thor's settings. A recorded
   run comes before any typed one. The app sends the performance mode, fan setting and
   tuning profile as text, so scoring publishes only the names it knows.

Base, Pro and Max share a GPU, so their data is pooled into one group (Adreno 740). The
Lite (Adreno 650) is a separate group. People still pick their model, which maps to its
group, and each result lists the models that contributed.

**Enough data.** A combination shows a result once three devices have reported it, and
the comparisons that link the driver to stock also come from three devices, so one
device can't set a ranked score. The maintainer's runs are the exception: a combination
the maintainer has tested shows right away, labeled "maintainer-tested". The
maintainer's device keys are listed in the scoring config. Combinations with only typed
data are labeled unverified.

## What people see

The app and the site show the same views from the same dataset.

- **Consoles:** the Results home lists consoles. Choosing one lists its players, each
  with its best driver, or "Stock is fine here" when nothing beats stock.
- **By player:** drivers ranked by score against stock, shown as a percentage (+12%).
  Each row has the number of devices, recorded or unverified status, the
  maintainer-tested label where it applies, glitch flags, and a link to the driver's
  release page. The recommended driver leads. Drivers built for another GPU, and drivers
  still short of three devices, are listed but not ranked.
- **By game:** the same comparison for one game, with average FPS, 1% low and stutters
  per minute.
- **One game across players:** each console lists its games. Choosing one ranks the players
  that have it by average FPS with each player's best driver there, then by 1% low. Players
  without a ranked driver come last, and nobody leads when the top two match on both
  numbers. Choosing a player shows its top run and the settings behind it. Muninn doesn't
  record resolution or in-game settings, so the view says that part of a gap between two
  players can come from those.
- The website opens on results. Each player and game has its own page with a link
  preview that names the leading driver. A comparison's preview names the leading player.

The visual design is recorded in `PRODUCT.md`, `DESIGN.md` and the surface briefs in
`.impeccable/surfaces/`. The mockups live outside the repository; `DESIGN.md` and the
briefs carry what a builder needs from them. All visual design goes through the
impeccable skill and all copy through the humanizer skill.

## Names and addresses

- Repository: `ThePrismSystem/muninn`, public. The local folder keeps its current name.
- Android application ID: `io.github.theprismsystem.muninn`. The release signing key
  scopes the Android ID the app sees, so a new key would give every device a new device
  key. Neither the application ID nor the signing key changes after the first release.
- Website: the `muninn-thor` Worker's `workers.dev` address, serving static files only.
  API: the Worker's `workers.dev` address, with a separate staging Worker. A custom
  domain can be added to either later.

## Architecture

```text
android/   Kotlin, Jetpack Compose, min SDK 33, Shizuku
api/       Cloudflare Worker (TypeScript), D1, R2
scoring/   TypeScript, run hourly and nightly by GitHub Actions
site/      Astro static site, no client JavaScript, Workers static assets
catalog/   Consoles, players, drivers, games and Thor models, as reviewed JSON
shared/    Submission and dataset schemas used by api, scoring and site
```

- **Data flow:** the app compresses each session with gzip and signs the compressed
  bytes. The Worker checks the signature, the device and the daily limit, stores the bytes
  unread in a private R2 bucket, marks the session pending in D1, and answers that it was
  received. It never reads the body, so it fits the free plan's 10 ms of CPU. An hourly
  Action takes the pending sessions, runs every check in Validation, computes the run
  metrics, and reports each session back to the Worker as accepted, held or refused. The
  app asks the Worker for a session's status. A nightly Action exports the session
  details and metrics, runs the scoring, and publishes the dataset (JSON and CSV) as
  static files on the site Worker, which serves static files without request limits, rebuilding
  the site with them. The app reads the same published dataset and caches
  it for offline use. Only the Worker reads D1 and the private bucket; the Actions go
  through its token-protected endpoints.
- **Raw data:** the published dataset carries each run's metrics but no frame
  timestamps, which stay in the private bucket. A one-time download link for a session's
  raw data, issued by the API so the maintainer controls how often raw files are served,
  isn't built (muninn-ymmn). Until it is, frame timestamps are never published.
- **R2 budget:** R2 bills past its free tier of 10 GB-month of storage, 1 million Class A
  operations (uploads) and 10 million Class B operations (reads) a month. The Worker is
  the only thing that touches R2. Before each upload it reserves the operation and the
  bytes, and before each read the operation, against counters in D1. Production may use
  80% of each allowance and staging 10%; past that the Worker answers 503 and never calls
  R2. Deletes are free, and a refused session's file is deleted.
- **Catalog:** consoles, players (name, kind, package names, the consoles they run,
  renderers, whether they load custom drivers, how to switch drivers), drivers, games and
  Thor models are JSON files in `catalog/`. Players and consoles are many to many.
  Adding a player is a pull request. Each driver repository's entry lists the GPUs it
  targets, and its releases inherit that; a release built for another GPU is listed but
  not ranked. The nightly job never commits to `main`. It finds new releases in the
  driver repositories and adds them to the catalog it publishes with the dataset, so the
  app picks them up without a new release.
- **Requested players:** after publishing, the nightly job counts the held sessions in apps the
  catalog lacks and opens one pull request with a draft entry for each app. The maintainer
  writes the driver steps and merges it, or closes it. An app in one of these pull requests is
  never asked for again. The job that opens it has no access to the API: it gets the apps'
  names, packages, versions, consoles and counts, with names cut down to plain characters,
  because a phone can send any text.
- **Games:** console games come from lists built from No-Intro and Redump DATs, a
  GameTDB database for the Switch, and IGDB for consoles no DAT covers (Switch 2, Wii U,
  DS and Vita), stored as titles only. No-Intro lists keep one title per game (1G1R).
  Redump DATs carry no parent/clone data, so their lists keep one title per name. Every player, native ports included, picks from its console's
  list. PC games for GameNative and similar apps come from a separate list. Games are
  always picked from a list, never typed.
- **Frame capture:** a Shizuku user service reads SurfaceFlinger's frame timestamps for
  the player's layer during the 60 seconds. It sits behind an interface, so tests use a
  fake. To capture frames, the service runs only `dumpsys SurfaceFlinger --list` and
  `dumpsys SurfaceFlinger --latency <layer>`. Its other commands read the Thor's settings
  and clock caps and the players' game lists, and each one must match its allowed form
  exactly before it runs. The app picks the player's layer that drew
  the most frames in the last second, polls its latency every 250 ms and keeps each
  actual present time once. Each poll returns the last 127 frames, so a poll that comes
  too late misses frames; the app counts that as a gap so the missing time isn't read as
  one slow frame. When a capture has a gap, the owner records the run again or marks it
  crashed. A crashed run has no metrics and counts toward the driver's glitch flag.
- **Releases:** tagged `v*` releases build a signed APK in CI and attach it to a GitHub
  Release. The signing key lives in the secrets of a `release` environment that only `v*`
  tags can deploy to.

## Repository standards

- The base from `~/git/new-repo-templating`: `lint.yml` (gitleaks, zizmor, actionlint,
  typos, markdownlint and the commit subject check), a link check in `links.yml` that runs
  weekly and on Markdown changes but isn't required, since outside sites go down, CodeQL for
  `java-kotlin`, `javascript-typescript` and `actions`, Scorecard, Renovate, the `main` and
  `release tags` rulesets through `apply-settings.sh`, and Codecov.
- The TypeScript parts use the template's TypeScript tooling: strict type-checked
  ESLint, Prettier, tsc, knip, cspell, and Vitest at 80% coverage. The Worker is tested
  with Cloudflare's Vitest pool.
- The template's Node addons each assume they own the root `package.json`, so the
  TypeScript parts become a pnpm workspace with the same checks in each package.
- The template has no Android addon. Android gets ktlint, detekt, Android Lint and JVM
  unit tests with Kover at 80% coverage, in `scripts/check-android.sh` and its own
  workflow, written in the template's style.
- Each part has its own CI job and Codecov flag, and every job is a required check.
- `setup.sh` refuses a target folder that already exists. This folder already has
  `CLAUDE.md` and the docs, so scaffold into a temporary folder and move the files in.
- `CLAUDE.md` is committed and kept up to date as the build goes on.

## Left to the builder

- How the frame timestamps are polled and turned into metrics, within the rules above.
- Which sensor the cooldown wait reads.
- Where game titles come from for PC.
- Endpoint shapes, the D1 schema and the dataset format.
- The chart library.
- How Kotlin code reads the shared schema.

## Later: the built-in benchmark

The benchmark has its own design in `2026-12-19-muninn-benchmark-design.md`: a game-like
scene drawn on every driver package the owner ticks, the way each player draws it, in a
second app so driver code never runs as Muninn.
