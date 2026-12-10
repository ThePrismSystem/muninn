# Muninn foundation implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stand up the public `ThePrismSystem/muninn` repo to the template's standard, with
the catalog schemas and seed data, and an Android app skeleton whose first feature is
the attestation probe the spec makes the first build task.

**Architecture:** The repo is scaffolded from `~/git/new-repo-templating` with the
`typescript-node` addon, then its root becomes a pnpm workspace root that holds shared
tooling only. TypeScript parts are workspace packages, each with its own check script and
CI jobs; this plan adds the first one, `shared`. The Android app is a Gradle project in
`android/` with its own check script and CI jobs.

**Tech Stack:** pnpm workspace, TypeScript (template config), Zod 4, Vitest; Kotlin,
Jetpack Compose, Gradle (Kotlin DSL, version catalog), ktlint, detekt, Android Lint,
Kover; GitHub Actions, Codecov, Renovate.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md`

**Where this plan sits.** The spec is built in six plans, each leaving working, tested
software: (1) this foundation; (2) scoring and the nightly dataset, including the games
list and driver release discovery; (3) the API Worker with attestation verification; (4)
the website; (5) the app's results screens; (6) the app's recording, typed entry,
submission and release workflow. Plan 3 depends on the finding from Task 5 here.

## Global Constraints

- Repository `ThePrismSystem/muninn`, public. The local folder keeps its name.
- Android application ID `io.github.theprismsystem.muninn`; debug builds add the suffix
  `.debug`. Kotlin, Jetpack Compose, min SDK 33, compile and target SDK 36.
- TypeScript follows the template's config: strict, `noUncheckedIndexedAccess`, no
  `eslint-disable` comments, no `as any`, no `as unknown as`.
- Each part's tests fail under 80% of lines (Vitest thresholds, Kover `minBound(80)`) and
  upload to Codecov under the part's own flag. Codecov's patch target is 90%.
- Every CI job is a required check and is listed in `.github/repo-standards.json`.
  Workflows start with `permissions: {}`, pin actions to full SHAs with the version in a
  comment, and check out with `persist-credentials: false`.
- Commits are signed and follow Conventional Commits. After the first push, every change
  reaches `main` through a pull request.
- Never commit driver binaries, game files, ROMs, BIOS files, keys, keystores, or an
  attestation chain from a real device.
- All prose (README, catalog README, probe report text) follows the humanizer rules: plain
  sentences, no em or en dashes.
- Device steps are run by the maintainer on their Thor. The agent asks; it doesn't
  improvise around a missing device.
- New dependencies use the latest stable release at least 7 days old, matching
  Renovate's `minimumReleaseAge`.

## Review Focus

- A catalog file with malformed JSON: the error names the file. Test in Task 3.
- A catalog key misspelled (`"consloes"`): rejected, not silently ignored. Test in Task 2.
- Two players claiming the same Android package: rejected, because the app will match a
  running game to its player by package. Test in Task 2.
- A Thor that refuses device-properties attestation: the probe retries without them and
  says so. Test in Task 4.
- Key attestation failing outright: the probe reports the reason and still writes its
  report. Test in Task 4.

---

### Task 1: Scaffold the repository and publish it

**Files:**

- Create (from the template): `.github/**`, `scripts/check-base.sh`, `LICENSE`,
  `SECURITY.md`, `_typos.toml`, `renovate.json`, `.editorconfig`, `.gitattributes`,
  `.gitignore`, `.nvmrc`, `.husky/*`, `commitlint.config.js`, `cspell.config.yaml`,
  `.prettierrc.js`, `.prettierignore`, `eslint.config.js`, `pnpm-workspace.yaml`,
  `tsconfig.node.json`, `package.json`, `README.md`
- Rename: template `tsconfig.json` to `tsconfig.base.json`
- Delete (template files this layout doesn't use): `src/`, `.env.example`,
  `tsconfig.build.json`, `vitest.config.ts`, `knip.json`, `codecov.yml`,
  `.github/workflows/typescript.yml`
- Modify: `CLAUDE.md` (Status section, layout table)

**Interfaces:**

- Produces: a workspace root `package.json` named `muninn` with scripts `format`
  (`prettier --check .`), `format:fix`, `prepare` (`husky`), and the template's
  tooling devDependencies minus `tsx`, `@t3-oss/env-core` and `zod`;
  `tsconfig.base.json` holding the template's `compilerOptions` without `rootDir`,
  `outDir`, `types` and `include`, for packages to extend.

- [ ] **Step 1: Scaffold into a scratch folder**

Run: `~/git/new-repo-templating/setup.sh muninn "$SCRATCH/muninn" --addon typescript-node --visibility public --no-install`
Expected: "Project 'muninn' created at …", and `$SCRATCH/muninn/.git` exists.

- [ ] **Step 2: Copy it in without overwriting anything**

Run: `comm -12 <(cd "$SCRATCH/muninn" && find . -type f -not -path './.git/*' | sort) <(find . -type f | sort)`
Expected: no output. Then `cp -a "$SCRATCH/muninn/." .`

- [ ] **Step 3: Turn the root into a workspace root**

Apply the Files list above. Remove the `typescript-node` source scripts (`dev`,
`build`, `typecheck`, `test*`, `knip`, `spell`) from the root `package.json`; packages
define their own. Keep `scripts/check-typescript.sh` for Task 2. Append to `.gitignore`:
`.gradle/`, `.kotlin/`, `android/**/build/`, `local.properties`, `*.jks`, `*.keystore`,
`.wrangler/`, `.astro/`, `coverage/`. Add `.impeccable/mocks/` and `.impeccable/review/`
to `_typos.toml`'s `extend-exclude` and to `.prettierignore`.

- [ ] **Step 4: Replace the template README**

Write `README.md`: what Muninn is (two sentences from the spec's "Why"), the parts and
their folders, that it's being built plan by plan, and licensing: code MIT, published
dataset CC BY 4.0. Humanizer rules apply.

- [ ] **Step 5: Set the manifest for this stage**

In `.github/repo-standards.json`, set `"addons": []`, `"coverage": false`, and
`requiredChecks` to `gitleaks`, `zizmor`, `actionlint`, `typos`, `markdownlint`,
`conventional-commits`, `analyze (actions)` and `analyze (javascript-typescript)`, each
with `integration_id` 15368. Set `"repoSettings": {"has_issues": true, "has_discussions": false}`
so people can report a bad catalog entry.

- [ ] **Step 6: Update CLAUDE.md**

Status: scaffolded from new-repo-templating; parts land plan by plan, listed in
`docs/superpowers/plans/`. Add `shared/` (TypeScript: catalog and data schemas shared
by api, scoring and site) to the layout table.

- [ ] **Step 7: Install and run the checks**

Run: `pnpm install && pnpm format && scripts/check-base.sh all`
Expected: install succeeds, Prettier reports nothing to change, every base step passes.

- [ ] **Step 8: Commit**

Run `git add -A && git diff --cached --stat`, confirm no keystore, chain or binary
appears, then `git commit -m "chore: scaffold from new-repo-templating"`.

- [ ] **Step 9: Publish (ask the maintainer first; this creates a public repo)**

Run: `gh repo create ThePrismSystem/muninn --public --source . --push`, then
`~/git/new-repo-templating/apply-settings.sh ThePrismSystem/muninn`.
Ask the maintainer to link the repo in Codecov and run
`gh secret set CODECOV_TOKEN -R ThePrismSystem/muninn` themselves.
Expected: `gh run list -R ThePrismSystem/muninn --limit 10` shows `lint` and `codeql`
runs completing successfully.

- [ ] **Step 10: Branch for the rest of this plan**

Run `/branch` with `feat/foundation`. Tasks 2 to 5 commit to this branch.

---

### Task 2: Workspace checks and the catalog schemas in `shared`

**Files:**

- Create: `scripts/lib/typescript-steps.sh` (from `scripts/check-typescript.sh`),
  `scripts/check-shared.sh`, `.github/workflows/shared.yml`, `codecov.yml`, `knip.json`,
  `shared/package.json`, `shared/tsconfig.json`, `shared/vitest.config.ts`,
  `shared/src/index.ts`, `shared/src/catalog/schema.ts`,
  `shared/src/catalog/validate.ts`
- Test: `shared/src/catalog/validate.test.ts`
- Delete: `scripts/check-typescript.sh`
- Modify: `pnpm-workspace.yaml` (`packages: [shared]`), `.github/repo-standards.json`,
  `cspell.config.yaml` (project words), `CLAUDE.md` (checks)

**Interfaces:**

- Produces, from `@muninn/shared` (package `exports` point at `./src/index.ts`, so
  consumers compile the source and `shared` has no build step):

```ts
export const GPU_GROUPS: readonly ["adreno-740", "adreno-650"];
export type GpuGroupId = (typeof GPU_GROUPS)[number];
export const GPU_FAMILIES: readonly ["adreno-6xx", "adreno-7xx", "adreno-8xx"];
export type GpuFamily = (typeof GPU_FAMILIES)[number];
export const consoleSchema, playerSchema, driverSourceSchema, thorModelSchema, rawCatalogSchema; // Zod
export type Console, Player, DriverSource, ThorModel, Catalog; // z.infer of the above
export function validateCatalog(raw: unknown): Catalog; // throws CatalogError
export class CatalogError extends Error { readonly issues: readonly CatalogIssue[] }
export interface CatalogIssue { readonly path: string; readonly message: string }
```

- `scripts/lib/typescript-steps.sh` defines `typescript_main <package-dir> "<steps>" <step>`.
  Steps: `lint` (root `pnpm format`, the package's `lint`, `pnpm audit --audit-level moderate`
  unless `SKIP_AUDIT=1`), `typecheck`, `test` (`test:unit:coverage` when defined, else
  `test:coverage`), `quality` (`pnpm knip --workspace <dir>`, the package's `spell`),
  `build`, and `all`. A step not in `<steps>` exits 2 with usage.

Schema rules (all objects strict, so unknown keys fail):

| Type           | Fields                                                                                                                                                                                                                                                           |
| -------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Console`      | `id` slug, `name` non-empty                                                                                                                                                                                                                                      |
| `Player`       | `id` slug, `name`, `kind` `"emulator" \| "native-port"`, `consoles` slug[] (min 1), `packages` Android package names (min 1), `renderers` unique `("vulkan" \| "opengl")[]` (min 1), `customDrivers` `{ steps: string[] (min 1), writtenFor: string }` or `null` |
| `DriverSource` | `id` slug, `name`, `repository` `owner/name`, `gpuFamilies` `GpuFamily[]` (min 1)                                                                                                                                                                                |
| `ThorModel`    | `id` slug, `name`, `soc`, `gpu` (display name), `gpuGroup` `GpuGroupId`, `ramGb` positive integer                                                                                                                                                                |
| `Catalog`      | `{ consoles, players, driverSources, thorModels }`                                                                                                                                                                                                               |

Slug: `^[a-z0-9]+(?:-[a-z0-9]+)*$`. Package: `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$`.
Repository: `^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$`.

- [ ] **Step 1: Create the package and the check plumbing**

`shared/package.json` (`@muninn/shared`, `private`, `type: module`, dependency `zod`;
scripts `lint`, `typecheck`, `test`, `test:coverage`, `spell` as in the template).
`shared/tsconfig.json` extends `../tsconfig.base.json` with `include: ["src"]` and
`noEmit: true`. `shared/vitest.config.ts` is the template's, unchanged.
`scripts/check-shared.sh` sources the library and calls
`typescript_main shared "lint typecheck test quality" "$@"`.
`.github/workflows/shared.yml` copies the template's `typescript.yml` jobs as
`shared-lint`, `shared-typecheck`, `shared-test`, `shared-quality`, each running
`scripts/check-shared.sh <step>`; the Codecov upload uses `flags: shared` and
`files: shared/coverage/lcov.info`. `codecov.yml` follows the template's generated file
with one flag, `shared` (paths `shared/**`, carryforward), and `after_n_builds: 1`.
`knip.json` uses `workspaces` with `shared` (entry `src/index.ts`).

- [ ] **Step 2: Write the failing tests**

`validate.test.ts` builds a valid catalog with a local `catalogFixture()` helper and
varies it:

```ts
test("accepts a valid catalog", () => {
  expect(validateCatalog(catalogFixture())).toEqual(catalogFixture());
});
test("rejects a player whose console does not exist", () => {
  expectIssues(withPlayerConsoles(["wii"]), [
    { path: "players[0].consoles[0]", message: 'unknown console "wii"' },
  ]);
});
test("rejects a duplicate id within a list", () => {
  expectIssues(withConsoles([switchConsole, switchConsole]), [
    { path: "consoles[1].id", message: 'duplicate id "switch"' },
  ]);
});
test("rejects an unknown key", () => {
  expect(() => validateCatalog({ ...catalogFixture(), consloes: [] })).toThrow(CatalogError);
});
test("rejects a package claimed by two players", () => {
  expectIssues(twoPlayersWithPackage("dev.eden.duo"), [
    {
      path: "players[1].packages[0]",
      message: 'package "dev.eden.duo" is listed by more than one player',
    },
  ]);
});
test("rejects custom drivers without the vulkan renderer", () => {
  expectIssues(openGlOnlyWithCustomDrivers(), [
    { path: "players[0].customDrivers", message: "custom drivers need the vulkan renderer" },
  ]);
});
test("rejects a malformed repository", () => {
  expect(issuesOf(withRepository("not a repo"))[0]?.path).toBe("driverSources[0].repository");
});
test("reports every issue at once", () => {
  expect(issuesOf(withPlayerConsoles(["wii", "ps9"]))).toHaveLength(2);
});
```

`expectIssues(raw, expected)` asserts `validateCatalog` throws a `CatalogError` whose
`issues` equal `expected`; `issuesOf(raw)` returns them.

- [ ] **Step 3: Run them to see them fail**

Run: `pnpm --filter @muninn/shared test`
Expected: FAIL, `validateCatalog` is not exported.

- [ ] **Step 4: Implement the schemas and `validateCatalog(raw: unknown): Catalog`**

Parse with `rawCatalogSchema.safeParse`; map each Zod issue to a `CatalogIssue` with
the path formatted as `players[2].consoles[0]`. If parsing passes, run the cross checks
(duplicate ids per list, duplicate `repository`, packages across players, unknown
console references, custom drivers without vulkan), collecting every issue before
throwing.

- [ ] **Step 5: Run the checks**

Run: `pnpm install && scripts/check-shared.sh all`
Expected: every step passes; coverage reports at least 80% of lines.

- [ ] **Step 6: Register the checks**

Add `shared-lint`, `shared-typecheck`, `shared-test`, `shared-quality` and
`codecov/patch` to `requiredChecks` and set `"coverage": true`. Add the check commands
to `CLAUDE.md`.

- [ ] **Step 7: Commit**

```bash
git add -A && git diff --cached --stat
git commit -m "feat(shared): add catalog schemas and validation"
```

---

### Task 3: Seed the catalog

**Files:**

- Create: `catalog/consoles.json`, `catalog/players.json`, `catalog/driver-sources.json`,
  `catalog/thor-models.json`, `catalog/README.md`, `shared/src/node.ts`,
  `shared/src/catalog/load.ts`
- Test: `shared/src/catalog/load.test.ts`
- Modify: `shared/package.json` (`exports["./node"]` to `./src/node.ts`), `knip.json`
  (add the entry)

**Interfaces:**

- Consumes: `validateCatalog`, `CatalogError` from Task 2.
- Produces, from `@muninn/shared/node` (Node only, so the Worker and browser bundles
  never import `fs`): `loadCatalog(dir: string): Catalog`, which reads the four files
  and calls `validateCatalog`, and throws `CatalogError` with an issue whose `path` is the
  file name when a file is missing or isn't valid JSON.

Seed data:

| File                  | Entries                                                                                                                                                                                                                                                                       |
| --------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `thor-models.json`    | `thor-base` (8 GB), `thor-pro` (12 GB), `thor-max` (16 GB): Snapdragon 8 Gen 2, Adreno 740, `adreno-740`. `thor-lite`: Snapdragon 865, Adreno 650, `adreno-650`, 8 GB.                                                                                                        |
| `driver-sources.json` | The seven repositories in the spec's Constraints. `crueter/GameHub-8Elite-Drivers` has `gpuFamilies: ["adreno-8xx"]`. Take every other repository's families and display name from its own README; ask the maintainer about any README that doesn't say.                      |
| `consoles.json`       | `switch` (Nintendo Switch), `3ds` (Nintendo 3DS)                                                                                                                                                                                                                              |
| `players.json`        | `eden-duo` (emulator, `switch`), `azahar` (emulator, `3ds`, renderers vulkan and opengl), `peanuts-native` (native port, `switch`). Package names and driver steps come from the sources in the scratchpad's `src/` clones; `writtenFor` is the version those sources are at. |

- [ ] **Step 1: Write the failing tests**

```ts
test("loads the committed catalog", () => {
  const catalog = loadCatalog(fileURLToPath(new URL("../../../catalog", import.meta.url)));
  expect(catalog.thorModels.map((m) => [m.id, m.gpuGroup])).toEqual([
    ["thor-base", "adreno-740"],
    ["thor-pro", "adreno-740"],
    ["thor-max", "adreno-740"],
    ["thor-lite", "adreno-650"],
  ]);
  expect(catalog.driverSources).toHaveLength(7);
});
test("names the file that isn't valid JSON", () => {
  // temp dir with valid files except players.json = "{"
  expect(issuesFrom(() => loadCatalog(dir))).toEqual([
    { path: "players.json", message: expect.stringContaining("not valid JSON") },
  ]);
});
test("names a missing file", () => {
  expect(issuesFrom(() => loadCatalog(dirWithout("consoles.json")))[0]?.path).toBe("consoles.json");
});
```

`issuesFrom(fn)` runs `fn`, asserts it throws a `CatalogError` and returns its `issues`.

- [ ] **Step 2: Run them to see them fail**

Run: `pnpm --filter @muninn/shared test -- load`
Expected: FAIL, `loadCatalog` is not exported.

- [ ] **Step 3: Implement `loadCatalog(dir: string): Catalog`** with `node:fs` `readFileSync`.

- [ ] **Step 4: Write the seed files and `catalog/README.md`**

The README says how to add a console, player or driver source by pull request, that a
player lists every console it runs (Dolphin under GameCube and Wii), and that a player
whose console isn't confirmed from its own project page stays out. It also lists the
players from the spec not yet catalogued: Cemu, NetherSX2, Azahar RF, Asterwake, Banana
Native, Pocket Native, GameNative, DroidDeck, hakuX, PPSSPP Duo, Vita3K+, WatermelonDS,
Xendroid+, aPS3e, ARMSX2, ARMSX3, DuckStation, ARMSX1, Dolphin and RetroArch.

- [ ] **Step 5: Run the checks**

Run: `scripts/check-shared.sh all`
Expected: every step passes.

- [ ] **Step 6: Commit**

```bash
git add -A && git diff --cached --stat
git commit -m "feat(catalog): seed Thor models, driver sources and first players"
```

---

### Task 4: Android skeleton with the attestation probe

**Files:**

- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`,
  `android/gradle.properties`, `android/gradle/libs.versions.toml`,
  `android/gradle/wrapper/*`, `android/gradlew`, `android/gradlew.bat`,
  `android/config/detekt.yml`, `android/app/build.gradle.kts`,
  `android/app/proguard-rules.pro`, `android/app/src/main/AndroidManifest.xml`,
  `android/app/src/main/kotlin/io/github/theprismsystem/muninn/MainActivity.kt`,
  `.../muninn/DeviceOnly.kt`, `.../muninn/attestation/KeyAttester.kt`,
  `.../muninn/attestation/AttestationProbe.kt`,
  `.../muninn/attestation/AndroidKeyStoreAttester.kt`,
  `android/app/src/debug/AndroidManifest.xml`,
  `android/app/src/debug/kotlin/io/github/theprismsystem/muninn/attestation/ProbeActivity.kt`,
  `scripts/check-android.sh`, `.github/workflows/android.yml`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/attestation/AttestationProbeTest.kt`
- Modify: `.github/workflows/codeql.yml` (add `java-kotlin`), `codecov.yml`,
  `renovate.json` (only if it sets `enabledManagers`: add `gradle` and `gradle-wrapper`),
  `.github/repo-standards.json`, `CLAUDE.md`

**Interfaces:**

- Produces (reused by plan 6 for the real device key):

```kotlin
@Target(AnnotationTarget.CLASS) @Retention(AnnotationRetention.BINARY)
annotation class DeviceOnly // thin adapters over Android APIs; Kover skips them

enum class SecurityLevel { SOFTWARE, TRUSTED_ENVIRONMENT, STRONGBOX, UNKNOWN }
fun securityLevelOf(keyStoreLevel: Int): SecurityLevel // KeyProperties.SECURITY_LEVEL_*

sealed interface AttestationResult {
    data class Success(val chain: List<ByteArray>, val securityLevel: SecurityLevel) : AttestationResult
    data class Failure(val reason: String) : AttestationResult
}
interface KeyAttester {
    fun attest(challenge: ByteArray, includeDeviceProperties: Boolean): AttestationResult
}
data class ProbeReport(
    val securityLevel: SecurityLevel?, val devicePropertiesIncluded: Boolean,
    val chain: List<ByteArray>, val failure: String?,
)
class AttestationProbe(private val attester: KeyAttester) {
    fun run(challenge: ByteArray): ProbeReport
}
fun ProbeReport.toText(): String
```

Build decisions: one `app` module; JDK 17; JUnit 4 with `kotlin-test-junit`; ktlint
through the `org.jlleitschuh.gradle.ktlint` plugin; detekt through its Gradle plugin
with `config/detekt.yml` built on the defaults and `maxIssues: 0`; Android Lint with
`warningsAsErrors = true` and `abortOnError = true`; Kover verifying the debug variant
at `minBound(80)`, excluding classes annotated `DeviceOnly`, functions annotated
`androidx.compose.runtime.Composable`, and generated `BuildConfig`, `R` and
`ComposableSingletons` classes. Release builds minify with R8. `@DeviceOnly` goes only
on a class with no logic beyond calling platform APIs; anything that decides goes in a
tested class.

`scripts/check-android.sh <step>` follows the template's script layout. Steps and CI jobs:

| Step    | CI job          | Runs (`./gradlew -p android …`)                                                           |
| ------- | --------------- | ----------------------------------------------------------------------------------------- |
| `lint`  | `android-lint`  | `ktlintCheck detekt lintDebug`                                                            |
| `test`  | `android-test`  | `testDebugUnitTest koverVerifyDebug koverXmlReportDebug`, then upload with flag `android` |
| `build` | `android-build` | `assembleDebug assembleRelease`                                                           |

Each job: checkout, `actions/setup-java` (temurin 17), `gradle/actions/setup-gradle`
(which validates the wrapper), then the script step.

- [ ] **Step 1: Create the Gradle project**

Generate the wrapper with the latest stable Gradle (download the distribution to the
scratchpad and check it against the published SHA-256, then `gradle wrapper`). Write the
version catalog with the latest stable AGP, Kotlin, Compose BOM, Material 3,
activity-compose, ktlint-gradle, detekt and Kover. `MainActivity` (`@DeviceOnly`) shows
the app name in a Material 3 `Text`; results screens come in plan 5.

- [ ] **Step 2: Write the failing tests**

`AttestationProbeTest` uses a `FakeKeyAttester` that returns queued results and records
each call's `(challenge, includeDeviceProperties)`.

```kotlin
@Test fun includesDevicePropertiesWhenSupported() {
    val report = probe(success(chainOf(3), SecurityLevel.TRUSTED_ENVIRONMENT)).run(challenge)
    assertTrue(report.devicePropertiesIncluded)
    assertEquals(SecurityLevel.TRUSTED_ENVIRONMENT, report.securityLevel)
    assertEquals(3, report.chain.size)
    assertEquals(listOf(true), fake.calls.map { it.second })
}
@Test fun retriesWithoutDevicePropertiesWhenRefused() {
    val report = probe(failure("device ids not supported"), success(chainOf(3), SecurityLevel.TRUSTED_ENVIRONMENT)).run(challenge)
    assertFalse(report.devicePropertiesIncluded)
    assertNull(report.failure)
    assertEquals(listOf(true, false), fake.calls.map { it.second })
}
@Test fun reportsTheReasonWhenAttestationFailsBothWays() {
    val report = probe(failure("first"), failure("no hardware keystore")).run(challenge)
    assertEquals("no hardware keystore", report.failure)
    assertTrue(report.chain.isEmpty())
}
@Test fun passesTheChallengeThrough() {
    probe(success(chainOf(1), SecurityLevel.SOFTWARE)).run(challenge)
    assertContentEquals(challenge, fake.calls.single().first)
}
@Test fun textReportListsTheFindingsAndEachCertificate() {
    val text = ProbeReport(SecurityLevel.STRONGBOX, false, chainOf(2), null).toText()
    assertContains(text, "Security level: STRONGBOX")
    assertContains(text, "Device properties: not included")
    assertEquals(2, Regex("-----BEGIN CERTIFICATE-----").findAll(text).count())
}
@Test fun textReportStatesAFailure() {
    assertContains(ProbeReport(null, false, emptyList(), "no hardware keystore").toText(), "Failed: no hardware keystore")
}
@Test fun mapsKeyStoreSecurityLevels() {
    assertEquals(SecurityLevel.SOFTWARE, securityLevelOf(KeyProperties.SECURITY_LEVEL_SOFTWARE))
    assertEquals(SecurityLevel.TRUSTED_ENVIRONMENT, securityLevelOf(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT))
    assertEquals(SecurityLevel.STRONGBOX, securityLevelOf(KeyProperties.SECURITY_LEVEL_STRONGBOX))
    assertEquals(SecurityLevel.UNKNOWN, securityLevelOf(KeyProperties.SECURITY_LEVEL_UNKNOWN))
}
```

- [ ] **Step 3: Run them to see them fail**

Run: `./gradlew -p android testDebugUnitTest`
Expected: compilation fails, `AttestationProbe` is unresolved.

- [ ] **Step 4: Implement the probe and the adapters**

`AttestationProbe.run` tries with device properties, falls back without them on
`Failure`, and returns the second failure's reason if both fail. `toText()` writes one
line each for security level, device properties (`included` / `not included`), chain
length and failure, then each certificate as PEM (Base64 MIME, 64-character lines).
`AndroidKeyStoreAttester` (`@DeviceOnly`) deletes and regenerates an EC P-256 signing key
under alias `muninn-attestation-probe` with `setAttestationChallenge` and
`setDevicePropertiesAttestationIncluded`, reads the chain's DER and the key's
`KeyInfo.securityLevel`, and returns `Failure(e.message)` on `GeneralSecurityException`
or `ProviderException`. `ProbeActivity` (debug source set, `@DeviceOnly`, exported in the
debug manifest only) makes a 32-byte challenge with `SecureRandom`, runs the probe,
writes `toText()` to `filesDir/attestation-probe.txt` and shows it in a scrolling
`Text`.

- [ ] **Step 5: Wire the checks and CI**

Write `scripts/check-android.sh` and `.github/workflows/android.yml` per the table.
Add `java-kotlin` to `codeql.yml` with `build-mode: manual`: set up JDK 17, then
`./gradlew -p android assembleDebug`. Add the `android` flag to `codecov.yml` (paths
`android/**`, carryforward) and raise `after_n_builds` to 2.

- [ ] **Step 6: Run every Android check**

Run: `scripts/check-android.sh lint && scripts/check-android.sh test && scripts/check-android.sh build`
Expected: all pass; Kover reports at least 80% line coverage for the debug variant.

- [ ] **Step 7: Register the checks**

Add `android-lint`, `android-test`, `android-build` and `analyze (java-kotlin)` to
`requiredChecks`. Add the Android commands to `CLAUDE.md`.

- [ ] **Step 8: Commit**

```bash
git add -A && git diff --cached --stat
git commit -m "feat(android): add app skeleton with key attestation probe"
```

---

### Task 5: Run the probe on the maintainer's Thor and record the result

**Files:**

- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` ("Identity and abuse")

**Interfaces:**

- Consumes: the debug build and `ProbeActivity` from Task 4.
- Produces: a recorded finding plan 3 builds the Worker's attestation check against:
  security level, whether device properties attestation works, whether the root is
  Google's, and whether any certificate in the chain is revoked.

- [ ] **Step 1: Ask the maintainer to connect their Thor with USB debugging on**, then run
      `./gradlew -p android installDebug`.

- [ ] **Step 2: Run the probe**

Run: `adb shell am start -n io.github.theprismsystem.muninn.debug/io.github.theprismsystem.muninn.attestation.ProbeActivity`
then `adb shell run-as io.github.theprismsystem.muninn.debug cat files/attestation-probe.txt > ~/muninn-attestation/thor-probe.txt`
Expected: the report shows a security level or a failure reason. The file stays outside
the repo.

- [ ] **Step 3: Check revocation and the root**

Split the PEM blocks into files, print each serial with `openssl x509 -noout -serial`,
and check none appears (lowercase hex) in the `entries` of
`curl -s https://android.googleapis.com/attestation/status`. Compare the last
certificate's public key (`openssl x509 -noout -pubkey`) with the root certificates
published on developer.android.com under Key attestation.

- [ ] **Step 4: Record the finding**

Add a short paragraph under "Identity and abuse" stating the four results and the
policy that follows from the spec: hardware-backed and unrevoked means the Worker
requires it; software-only means production accepts software-level attestation as the
spec allows. Humanizer rules apply.

- [ ] **Step 5: Commit**

```bash
git add docs/superpowers/specs/2026-12-10-muninn-design.md
git commit -m "docs(spec): record the Thor's key attestation result"
```

- [ ] **Step 6: Open the pull request and register the checks**

Run `/openpr`. When every check passes and the maintainer has merged it, run
`~/git/new-repo-templating/apply-settings.sh ThePrismSystem/muninn` so the new jobs
become required.
Expected: `apply-settings.sh` reports the ruleset updated with the shared, android and
`java-kotlin` checks.
