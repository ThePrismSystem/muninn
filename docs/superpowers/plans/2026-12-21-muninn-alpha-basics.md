# Muninn Alpha Basics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Muninn as a signed alpha: a release APK built from a version tag, the notification permission asked for, every player a Thor owner is likely to run in the catalog, and a README that gets an owner from install to a recorded session.

**Architecture:** A tag workflow builds `:app` unsigned in one job, with the version taken from the tag, then signs it in a second job that holds the key and never runs Gradle, and attaches it to a GitHub prerelease. Muninn asks for `POST_NOTIFICATIONS` when the owner starts a recorded session. New players are catalog data checked against each project's own source.

**Tech Stack:** GitHub Actions, Gradle (Kotlin DSL), Kotlin and Jetpack Compose, the catalog JSON with the shared Zod schema.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` ("Releases", "Catalog", "Names and addresses"). Beans: `muninn-sg52`, `muninn-sv8y`, `muninn-5rmi`, `muninn-bmyp`.

## Global Constraints

- "Tagged `v*` releases build a signed APK in CI and attach it to a GitHub Release. The signing key lives in repository secrets."
- "Neither the application ID nor the signing key changes after the first release." Application ID `io.github.theprismsystem.muninn`.
- "v1 ships signed APKs on GitHub Releases, which Obtainium can track." No Play Store.
- Actions pinned to SHAs; `permissions: {}` at the top of a workflow and the least each job needs; zizmor and actionlint pass.
- The `release tags` ruleset forbids deleting or moving a `v*` tag, so a failed release is retried with a new tag.
- "A player only goes in once its own project page confirms which consoles it runs." Driver steps name the player version they were written for. The catalog holds names and links only.
- Players with custom drivers must list the `vulkan` renderer; no package may belong to two players.
- All prose (README, PR body, app copy) goes through the humanizer skill. No emojis; never mention AI tools.
- Commits: conventional, signed, body lines of at most 100 characters. Each commit carries its bean updates.

## Review Focus

1. A tag that isn't a version (`v1`, `vtest`, `v0.1.0-beta`): the workflow stops before building, naming the tag, and creates no release.
2. A tag run with a signing secret missing, the wrong key, or a commit that isn't on main: the workflow fails and attaches nothing.
3. CI's `assembleRelease` on pull requests, with no version properties: still builds as 0.0.0, unsigned, exactly as now.
4. The owner denies notifications: the session still opens, and recording works without the notification.
5. A new player whose package or consoles can't be confirmed from its own source: it stays out, with a ledger ruling, and the bean lists it as not added.

---

### Task 1: Version from the tag

**Files:**

- Modify: `android/app/build.gradle.kts`
- Create: `scripts/release-version.sh`

**Interfaces:**

- Produces: Gradle properties `muninn.versionName` (default `0.0.0`) and `muninn.versionCode` (default `1`). `scripts/release-version.sh <tag>` prints `name=<version>` and `code=<versionCode>` lines, or exits 1 with `not a release tag: <tag>` on stderr.

- [ ] **Step 1: Write `scripts/release-version.sh`**

Accepts `vX.Y.Z` and `vX.Y.Z-(alpha|beta|rc).N`, with X, Y, Z and N from 0 to 99 and no leading zeros. The code keeps version order:
`code = ((X*100 + Y)*100 + Z)*1000 + stage*100 + N`, stage alpha 0, beta 1, rc 2, and a plain release is stage 9 with N 0. A code of 0 is refused, since Android needs at least 1.

- [ ] **Step 2: Check it against these tags**

Run each through the script.
Expected:

| Tag                                                                           | Output                              |
| ----------------------------------------------------------------------------- | ----------------------------------- |
| `v0.1.0-alpha.1`                                                              | `name=0.1.0-alpha.1`, `code=100001` |
| `v0.1.0-rc.2`                                                                 | `name=0.1.0-rc.2`, `code=100202`    |
| `v0.1.0`                                                                      | `name=0.1.0`, `code=100900`         |
| `v1.2.3`                                                                      | `name=1.2.3`, `code=10203900`       |
| `v1`, `vtest`, `v0.1.0-beta`, `v0.1.0-alpha.100`, `v0.01.0`, `v0.0.0-alpha.0` | exit 1, `not a release tag: <tag>`  |

- [ ] **Step 3: Read the version in `android/app/build.gradle.kts`**

`versionName` and `versionCode` come from the two properties, with today's values as defaults.

- [ ] **Step 4: Verify the version reaches the APK**

Run: `./gradlew :app:assembleRelease -Pmuninn.versionName=0.1.0-alpha.1 -Pmuninn.versionCode=100001` in `android/`.
Expected: `aapt2 dump badging` on the unsigned APK shows `versionCode='100001' versionName='0.1.0-alpha.1'`.

- [ ] **Step 5: Run the Android checks**

Run: `scripts/check-android.sh all`
Expected: exit 0.

- [ ] **Step 6: Commit**

```bash
git add android/app/build.gradle.kts scripts/release-version.sh .beans
git commit -m "build(android): take the release version from Gradle properties"
```

### Task 2: Release workflow

**Files:**

- Create: `.github/workflows/release.yml`
- Modify: `CLAUDE.md` (the release workflow and `scripts/release-version.sh`, through the humanizer)

**Interfaces:**

- Consumes: Task 1's script and properties.
- Produces: repository secrets the owner adds: `MUNINN_KEYSTORE_BASE64`, `MUNINN_KEYSTORE_PASSWORD`, `MUNINN_KEY_ALIAS`, `MUNINN_KEY_PASSWORD`; and `android/release-certificate.sha256`, the release certificate's SHA-256, committed when the owner makes the key.

- [ ] **Step 1: Write the workflow**

On `push` of tags `v*`, `permissions: {}` at the top. Actions at the SHAs `android.yml` pins, plus `actions/upload-artifact` and `actions/download-artifact` pinned the same way. Scripts read the tag from `env`, and the workflow never interpolates it into them.

Job `build`, `contents: read`, no secrets:

1. Checkout with `persist-credentials: false`, submodules and `fetch-depth: 0`. Fail unless the tagged commit is an ancestor of `origin/main`.
2. Run `scripts/release-version.sh` on the tag.
3. `setup-java` (Temurin 17) and `setup-gradle` with `cache-disabled: true`, so a release never restores a cache another workflow wrote.
4. Build `:app:assembleRelease` with the two properties and upload the unsigned APK as an artifact.

Job `release`, needs `build`, `contents: write`, no Gradle and no project code beyond `release-certificate.sha256`:

1. Fail with a named message if a secret is empty or `android/release-certificate.sha256` is missing.
2. Download the artifact, decode the keystore into `$RUNNER_TEMP`, then `zipalign` and `apksigner sign` with the newest `$ANDROID_HOME/build-tools/<version>`. Delete the keystore afterward, even on failure.
3. `apksigner verify --print-certs`, and fail unless the certificate's SHA-256 is the committed one.
4. Name it `muninn-<version>.apk`, write its SHA-256 beside it, and run `gh release create <tag> --verify-tag` with both files, `--generate-notes`, the title `Muninn <version>`, and `--prerelease` when the version has a `-`.

- [ ] **Step 2: Check the signing steps with a throwaway key**

Run the `release` job's signing and verifying commands locally on Task 1's APK, with a throwaway keystore in the scratchpad.
Expected: the APK verifies, its certificate matches the throwaway's SHA-256, and a different SHA-256 fails the comparison.

- [ ] **Step 3: Lint it**

Run: `scripts/check-base.sh all`
Expected: exit 0, with actionlint and zizmor reporting nothing for `release.yml`.

- [ ] **Step 4: Commit**

```bash
git add .github/workflows/release.yml CLAUDE.md .beans
git commit -m "ci: build and attach a signed APK for each version tag"
```

The first real run needs the owner's key and secrets; it happens after merge, with the owner, and is not part of this plan.

### Task 3: Ask for notification permission

**Files:**

- Modify: `android/app/src/main/AndroidManifest.xml`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/ui/screens/CaptureTools.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/MainActivity.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/ui/screens/RecordScreen.kt:224`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/app/ManifestTest.kt`

**Interfaces:**

- Produces: `CaptureTools.askForNotifications: () -> Unit`.

- [ ] **Step 1: Write the failing test**

`ManifestTest.declaresNotificationPermission()` reads `src/main/AndroidManifest.xml` from the module directory and asserts it holds `android.permission.POST_NOTIFICATIONS` in a `uses-permission`.

- [ ] **Step 2: Run it to see it fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*ManifestTest*'` in `android/`.
Expected: FAIL, the permission isn't declared.

- [ ] **Step 3: Declare it and ask for it**

Add the `uses-permission`. `MainActivity.captureTools()` registers a `RequestPermission` launcher and passes `askForNotifications`, which launches it only when `POST_NOTIFICATIONS` isn't granted. Record's `START_SESSION` calls `tools.askForNotifications()`, then opens the setup as now, whatever the answer. Android stops showing the prompt after the owner declines twice.

- [ ] **Step 4: Run the test to see it pass, then every Android check**

Run: `scripts/check-android.sh all`
Expected: exit 0.

- [ ] **Step 5: Check it on the emulator**

Install the debug build on `emulator-5600` with Shizuku started and the overlay allowed (`appops set … SYSTEM_ALERT_WINDOW allow`). Press Start a session: Android's notification prompt shows, and the setup opens behind it. Deny it, go back and press Start a session again: the setup opens. `adb shell dumpsys package io.github.theprismsystem.muninn.debug | grep POST_NOTIFICATIONS` shows the grant state. Still denied, record one run of the camera preview (CLAUDE.md, "To record a session on the emulator"): the bar shows, the minute is measured and the run is kept.

- [ ] **Step 6: Commit**

```bash
git add android/app .beans
git commit -m "fix(android): ask for notification permission when a session starts"
```

### Task 4: Add the missing players

**Files:**

- Modify: `catalog/players.json`
- Modify: `catalog/README.md` (only if a player turns out to need a note)

**Interfaces:**

- Consumes: the player schema in `shared/src/catalog/schema.ts` (`id`, `name`, `kind`, `consoles`, `packages`, `renderers`, `customDrivers` with `steps` and `writtenFor`).

- [ ] **Step 1: Confirm each player from its own source**

For each of Cherry Native, 3decker-NX, DroidPlay Core, Eden, Citron, PPSSPP (with PPSSPP Gold), Vita3K, XenDroid, aX360e and X360 Mobile, read its source through `gh api` or its official release page. Never clone or run it. Record these in the ledger:

- the source and the newest release's version
- the `applicationId` of every flavor and suffix it releases, from the release APK's manifest or the Gradle file, or from the store listing for closed apps
- the consoles its README or site lists, and its renderers
- whether it loads custom drivers, and the menu path to its driver manager, from its strings or UI code

A player whose package or consoles can't be confirmed stays out, with a ruling, and so does any build whose package name is borrowed from another app, such as Eden's optimized build (`com.miHoYo.Yuanshen`, Genshin Impact's). Search once more for a Vulkan player that loads custom drivers on Android and isn't in the catalog or this list.

- [ ] **Step 2: Add the entries**

Each sits next to its family in `catalog/players.json`: Eden and Citron after Eden Duo; Cherry Native, 3decker-NX and DroidPlay Core after Banana Native; PPSSPP before PPSSPP Duo; Vita3K before Vita3K+; XenDroid, aX360e and X360 Mobile with Xendroid+. Steps follow the existing entries' style: set Vulkan first if the player has another renderer, open the driver manager, install and select, relaunch the game.

- [ ] **Step 3: Check the catalog and everything that reads it**

Run: `scripts/check-shared.sh all`, `scripts/check-scoring.sh test`, `scripts/check-site.sh test` and `scripts/check-android.sh test`.
Expected: all exit 0.

- [ ] **Step 4: Commit**

```bash
git add catalog .beans
git commit -m "feat(catalog): add the players Thor owners run that were missing"
```

### Task 5: Install and setup guide

**Files:**

- Modify: `README.md`

- [ ] **Step 1: Write the guide, through the humanizer**

A "Using Muninn" section goes before "Layout". It covers:

- installing from GitHub Releases with Obtainium: the repository URL, with prereleases turned on while Muninn is in alpha
- Shizuku: installed, started, set to start at boot, with Muninn allowed
- the overlay and notification permissions
- recording a session: the warm-up, the timed minute and one run per driver
- typing a session in from the player's own overlay
- what Muninn sends: the Thor model, its Android build, the player's version, the Thor's performance, fan and clock settings, temperatures, and each run's numbers or frame times

Frame times stay private. The app sends the device's Android ID, and the server keeps only a keyed hash of it. Wording follows `privacy_line` and `privacy_line_recorded` in `strings.xml`. Replace the README's Status section, which still calls the repository a skeleton.

- [ ] **Step 2: Check it**

Run: `scripts/check-base.sh all`
Expected: exit 0. Then check each link in the new section answers 200; `links.yml` checks them again in CI.

- [ ] **Step 3: Commit**

```bash
git add README.md .beans
git commit -m "docs: explain how to install Muninn and record a session"
```
