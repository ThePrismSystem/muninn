# Driver Packages Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every driver package from the catalog's sources can be downloaded and load-checked on the owner's Thor by a second app, Muninn Bench, with the results listed in Muninn's Debug info.

**Architecture:** The catalog gains three sources, per-source package rules and, per release, the packages GitHub lists. Muninn Bench (`android/bench`) downloads, verifies and unpacks packages and loads each through libadrenotools in a fresh `:visit` process; Muninn binds to it through a signature-protected service and shows what it reports. A small Kotlin module, `:bench-contract`, holds the messages both apps exchange.

**Tech Stack:** TypeScript and Zod (`shared`, `scoring`), Kotlin, kotlinx.serialization and Jetpack Compose (`android`), C++20 with the NDK and libadrenotools (`android/bench`), Gradle with Kover, ktlint and detekt.

**Spec:** `docs/superpowers/specs/2026-12-19-muninn-benchmark-design.md` (build step 1, "Driver packages", and the Constraints and Architecture sections).

## Global Constraints

- Driver code never runs as Muninn. Drivers load only in Muninn Bench, package `io.github.theprismsystem.muninn.bench` (`.debug` suffix in debug builds), which holds none of Muninn's keys or data.
- Muninn reaches Muninn Bench only through a service guarded by a signature-level permission, `io.github.theprismsystem.muninn.permission.BENCH` (`.debug` suffix in debug builds), declared identically in both manifests.
- Drivers load through libadrenotools (BSD-2-Clause), one driver per process; the app's native libraries are extracted (`useLegacyPackaging = true`).
- A package's `meta.json` minimum Android level isn't trusted; the load check decides.
- minSdk 33 (the Thor runs Android 13). NDK `30.0.16248370`, CMake `3.31.6`, ABIs `arm64-v8a` and `x86_64`.
- No driver binaries in the repo. Test zips are built in test code from hand-written bytes, never real drivers.
- The catalog holds names and links only: packages are asset names, URLs, sizes, digests and GPU families.
- Kotlin stays below 2.4.30 (CodeQL's limit, pinned in `renovate.json`).
- Prose (docs, CLAUDE.md, app copy, PR text) goes through the humanizer skill; the Debug info button goes through the impeccable skill.
- Conventional commits, signed, body lines at most 100 characters.

## Review Focus

- A GitHub download URL that redirects (GitHub answers asset URLs with a 302 to its object store): the download follows it and verifies the bytes it ends at. Pinned by `followsARedirect` in Task 5.
- A release whose assets are all skipped or for other GPU families (v3kt0r's Magisk-only assets, GameHub's 8xx builds): the newest-packages pick moves to an older release instead of listing nothing. Pinned by `skipsAReleaseWithNoPackageForTheFamily` in Task 4.
- A driver that crashes the process while loading: the result says it crashed, and the next package still gets a fresh process. Pinned by `aCrashedVisitFailsAndTheQueueGoesOn` in Task 6.
- Muninn and Muninn Bench built from different contract versions: Debug info says which side is older instead of showing nothing. Pinned by `aContractMismatchSaysSo` in Task 7.
- An asset GitHub gives no digest for: it downloads without a check and is stored by the SHA-256 Muninn Bench computes. Pinned by `acceptsAPackageWithoutADigest` in Task 5.

---

### Task 1: Package rules and the three new sources in the catalog

**Files:**

- Modify: `shared/src/catalog/schema.ts`
- Modify: `shared/src/catalog/validate.ts`
- Modify: `shared/src/index.ts`
- Modify: `shared/src/catalog/load.test.ts`
- Modify: `catalog/driver-sources.json`
- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` (the list of driver repositories under Constraints)
- Test: `shared/src/catalog/validate.test.ts`

**Interfaces:**

- Produces: `packageRuleSchema`, `PackageRule` = `{ match: string; skip: true } | { match: string; gpuFamilies: GpuFamily[] }`; `driverSourceSchema` gains `packageRules: PackageRule[]` (default `[]`); `driverPackageSchema`, `DriverPackage` = `{ name: string; url: string; sizeBytes: number; sha256: string | null; gpuFamilies: GpuFamily[] }`; `releaseSchema` gains `packages: DriverPackage[]`. All exported from `@muninn/shared`.

- [ ] **Step 1: Write the failing tests** in `validate.test.ts`, using the file's `purpleTurnip`, `catalogFixture()` and `issuesOf`. `issuesOf` needs a whole catalog to get past the parse, hence `withRules`. The existing test that compares `validateCatalog(catalogFixture())` with the fixture now expects `packageRules: []` on each source. In `load.test.ts`, the real catalog has 10 driver sources, not 7:

```ts
function withRules(packageRules: unknown[]) {
  return { ...catalogFixture(), driverSources: [{ ...purpleTurnip, packageRules }] };
}
test("a package rule's pattern must be a regular expression", () => {
  expect(issuesOf(withRules([{ match: "(", skip: true }]))).toContainEqual({
    path: "driverSources[0].packageRules[0].match",
    message: "not a regular expression",
  });
});
test("a package rule's families must be among its source's", () => {
  expect(issuesOf(withRules([{ match: "a8xx", gpuFamilies: ["adreno-8xx"] }]))).toContainEqual({
    path: "driverSources[0].packageRules[0].gpuFamilies",
    message: "adreno-8xx isn't one of the source's GPU families",
  });
});
test("a source without package rules has none", () => {
  expect(validateCatalog(catalogFixture()).driverSources[0]?.packageRules).toEqual([]);
});
```

- [ ] **Step 2: Run them to see them fail**

Run: `pnpm --filter @muninn/shared exec vitest run src/catalog/validate.test.ts`
Expected: FAIL (the schema rejects `packageRules` as an unknown key).

- [ ] **Step 3: Add the schemas and the check.** In `schema.ts`, the rule is a union of a `skip: z.literal(true)` object and a `gpuFamilies` object (min 1), both strict, `match: text`. `driverPackageSchema.sha256` is `z.string().regex(/^[0-9a-f]{64}$/).nullable()`, `sizeBytes` is `z.int().nonnegative()`, `gpuFamilies` min 1. `releaseSchema.packages` is `z.array(driverPackageSchema).default([])`, so a releases file written before this change still parses. In `validate.ts` add `packageRuleIssues(catalog)` to the list in `validateCatalog`, with exactly the two messages above.

- [ ] **Step 4: Run the shared tests**

Run: `scripts/check-shared.sh test`
Expected: PASS.

- [ ] **Step 5: Update the catalog.** In `catalog/driver-sources.json`:
  - `whitebelyash-turnip-ci`: `gpuFamilies` `["adreno-6xx", "adreno-7xx", "adreno-8xx"]`, `packageRules` `[{ "match": "^a8xx-", "gpuFamilies": ["adreno-8xx"] }]`.
  - `k11mch1`: `[{ "match": "^turnip_a8xx\\.zip$", "gpuFamilies": ["adreno-8xx"] }]`.
  - `stevenmxz-turnip`: `[{ "match": "^Turnip_Gen8_", "gpuFamilies": ["adreno-8xx"] }, { "match": "_a8xx\\.zip$", "gpuFamilies": ["adreno-8xx"] }, { "match": "_a6xx\\.zip$", "gpuFamilies": ["adreno-6xx"] }]`.
  - Add, after `balemuni-aurora`:
    - `{ "id": "faux123-turnip", "name": "faux123 Turnip", "repository": "faux123/turnip-faux123-driver", "gpuFamilies": ["adreno-6xx", "adreno-7xx", "adreno-8xx"] }`
    - `{ "id": "v3kt0r-turnip", "name": "v3kt0r Mesa Turnip", "repository": "v3kt0r-87/Mesa-Turnip-Builder", "gpuFamilies": ["adreno-6xx", "adreno-7xx", "adreno-8xx"], "packageRules": [{ "match": "MAGISK", "skip": true }] }`
    - `{ "id": "turnipz-sd865", "name": "TurnipZ", "repository": "AlexSanz0902/turnip-sd865-z", "gpuFamilies": ["adreno-6xx", "adreno-7xx"] }`
  - In the main spec's Constraints list of driver repositories, add the three repositories in the same style.

- [ ] **Step 6: Check the catalog and commit**

Run: `scripts/check-shared.sh all && scripts/check-base.sh all`
Expected: PASS.

```bash
git add shared catalog docs/superpowers/specs/2026-12-10-muninn-design.md
git commit -m "feat(catalog): add package rules and three Turnip sources"
```

### Task 2: Packages per release from GitHub

**Files:**

- Modify: `scoring/src/releases.ts`
- Modify: `scoring/src/testing/fixtures.ts`, `scoring/src/testing/submissions.ts` and any other test helper typed as `DriverSource`, `Release` or `Catalog` (sources gain `packageRules: []`, releases `packages`), `site/fixtures/sample/catalog.json`, `site/fixtures/empty/catalog.json`
- Test: `scoring/src/releases.test.ts`

**Interfaces:**

- Consumes: `DriverSource`, `DriverPackage`, `Release` from Task 1.
- Produces: `export function packagesOf(source: DriverSource, assets: readonly GithubAsset[]): DriverPackage[]` and `export interface GithubAsset { name: string; size: number; browser_download_url: string; digest?: string | null }`. Every `Release` from `discoverReleases` carries `packages`.

- [ ] **Step 1: Write the failing tests** in `releases.test.ts` (`describe("packagesOf")`), with a source whose families are `["adreno-6xx", "adreno-7xx"]`:
  - `onlyZipAssetsArePackages`: `vulkan.turnip.so` and `notes.txt` are left out, `Turnip-26.3.1-EMULATOR.zip` is kept.
  - `aSkipRuleLeavesAnAssetOut`: rule `{ match: "MAGISK", skip: true }` drops `Turnip-26.3.1-MAGISK-KSU.zip`.
  - `aFamilyRuleNarrowsTheFamilies`: rule `{ match: "_a6xx\\.zip$", gpuFamilies: ["adreno-6xx"] }` gives `v849_a6xx.zip` `["adreno-6xx"]`, while `v849.zip` gets the source's two families.
  - `theFirstMatchingRuleWins`: a skip rule listed before a family rule for the same name drops it.
  - `readsGitHubsDigest`: `digest: "sha256:" + "ab".repeat(32)` gives `sha256: "ab".repeat(32)`; `digest: null`, a missing digest and `"sha512:..."` give `null`.
  - `mapsTheFields`: `{ name, url: browser_download_url, sizeBytes: size }`.
  - In `describe("discoverReleases")`, extend "lists each source's published releases" so `release(...)` carries `assets` and the expected releases carry `packages`.

- [ ] **Step 2: Run them to see them fail**

Run: `pnpm --filter @muninn/scoring exec vitest run src/releases.test.ts`
Expected: FAIL (`packagesOf` is not exported).

- [ ] **Step 3: Implement `packagesOf`** and read `assets` in `githubReleasesSchema` (`z.array(z.object({ name, size: z.int().nonnegative(), browser_download_url: z.url(), digest: z.string().nullable().optional() }))`, default `[]`). Rules compare with `new RegExp(rule.match).test(name)`; the `.zip` check is case-insensitive.

- [ ] **Step 4: Update the fixtures.** Every release in the scoring fixtures and both site fixture catalogs gains `packages`. The sample catalog gives each release one or two made-up packages (for example `turnip_v26.1.0_R1.zip`, 12 MB, a made-up 64-character hex digest, `["adreno-6xx", "adreno-7xx"]`); the empty catalog's releases, if any, get `[]`.

- [ ] **Step 5: Run the affected checks**

Run: `scripts/check-scoring.sh all && scripts/check-site.sh test && scripts/check-shared.sh test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add scoring site/fixtures
git commit -m "feat(scoring): list each release's driver packages"
```

### Task 3: The contract module between Muninn and Muninn Bench

**Files:**

- Modify: `android/settings.gradle.kts` (`include(":bench-contract")`)
- Modify: `android/gradle/libs.versions.toml` (plugin `android-library`, id `com.android.library`, `version.ref = "agp"`)
- Modify: `android/build.gradle.kts` (`alias(libs.plugins.android.library) apply false`)
- Create: `android/bench-contract/build.gradle.kts`, `android/bench-contract/lint.xml` (copy of the app's)
- Create: `android/bench-contract/src/main/kotlin/io/github/theprismsystem/muninn/bench/contract/Contract.kt`
- Modify: `android/app/build.gradle.kts` (`kover(project(":bench-contract"))`)
- Test: `android/bench-contract/src/test/kotlin/io/github/theprismsystem/muninn/bench/contract/ContractTest.kt`

**Interfaces:**

- Produces (package `io.github.theprismsystem.muninn.bench.contract`):
  - `const val CONTRACT_VERSION = 1`, `const val BENCH_SERVICE = "io.github.theprismsystem.muninn.bench.BenchService"`, `const val MSG_CHECK = 1`, `const val MSG_STATE = 2`, `const val MSG_REPORT = 3`, `const val KEY_JSON = "json"`.
  - `@Serializable data class PackageRef(val source: String, val release: String, val name: String, val url: String, val sizeBytes: Long, val sha256: String?)` with `val id: String get() = "$source/$release/$name"`.
  - `@Serializable data class DriverProperties(val driverId: Int, val driverVersion: Long, val driverName: String, val driverInfo: String, val apiVersion: Long, val vendorId: Int, val deviceId: Int, val deviceName: String, val extensions: List<String>, val features: Map<String, Boolean>, val limits: Map<String, Long>)`.
  - `@Serializable sealed interface CheckOutcome` with `@SerialName("loads") data class Loads(val properties: DriverProperties)` and `@SerialName("fails") data class Fails(val reason: String)`.
  - `@Serializable enum class Phase { WAITING, DOWNLOADING, CHECKING, DONE }`.
  - `@Serializable data class PackageState(val id: String, val ref: PackageRef?, val phase: Phase, val downloadedBytes: Long = 0, val outcome: CheckOutcome? = null)`; `ref == null` and `id == STOCK_ID` (`const val STOCK_ID = "stock"`) is the stock driver.
  - `@Serializable data class CheckRequest(val contractVersion: Int, val packages: List<PackageRef>)`.
  - `@Serializable data class BenchReport(val contractVersion: Int, val benchVersion: String, val busy: Boolean, val packages: List<PackageState>)`.
  - `object BenchJson { fun encode(request: CheckRequest): String; fun decodeRequest(text: String): CheckRequest; fun encode(report: BenchReport): String; fun decodeReport(text: String): BenchReport }` with `ignoreUnknownKeys = true` and `classDiscriminator = "kind"`.
  - `fun vulkanVersionText(version: Long): String`: `major.minor.patch` as `version >> 22`, `(version >> 12) and 0x3ff`, `version and 0xfff` (Qualcomm and Mesa write driver versions the same way).

- [ ] **Step 1: Write the failing tests** in `ContractTest.kt`:
  - `aRequestRoundTrips` and `aReportRoundTrips` (a report holding a `Loads`, a `Fails` and a downloading package).
  - `anOutcomeNamesItsKind`: the encoded `Fails("x")` contains `"kind":"fails"`.
  - `aReportWithAFieldAddedLaterStillReads`: decoding a report JSON with an extra `"later": 1` key works.
  - `aPackageIdIsSourceReleaseAndName`: `PackageRef("k11mch1", "v26.0.0_R8", "Turnip_v26.0.0_R8.zip", ...)`.id == `"k11mch1/v26.0.0_R8/Turnip_v26.0.0_R8.zip"`.
  - `versionTextReadsQualcommAndVulkanVersions`: `vulkanVersionText((512L shl 22) or (676L shl 12) or 53)` == `"512.676.53"`; `vulkanVersionText((1L shl 22) or (3L shl 12) or 128)` == `"1.3.128"`.

- [ ] **Step 2: Run them to see them fail**

Run: `android/gradlew -p android :bench-contract:testDebugUnitTest`
Expected: FAIL (compilation: the types don't exist).

- [ ] **Step 3: Write the module.** An Android library, because Kover can only merge an Android module into the app's debug report: `build.gradle.kts` applies `android-library`, `kotlin-serialization`, `ktlint`, `detekt` (same `config/detekt.yml`) and `kover`; `namespace = "io.github.theprismsystem.muninn.bench.contract"`, `compileSdk` as the app, `minSdk = 33`, `lint { warningsAsErrors = true; abortOnError = true; lintConfig = file("lint.xml") }`; `kotlinx-serialization-json`, and `junit` plus `kotlin-test-junit` for tests. Then `Contract.kt` as above. The `testDebugUnitTest`, `lintDebug`, `ktlintCheck` and `detekt` tasks `check-android.sh` runs already cover every module.

- [ ] **Step 4: Run the tests and the Android checks**

Run: `scripts/check-android.sh lint && scripts/check-android.sh test`
Expected: PASS; `android/app/build/reports/kover/reportDebug.xml` lists `bench/contract/Contract.kt`.

- [ ] **Step 5: Commit**

```bash
git add android/settings.gradle.kts android/gradle/libs.versions.toml android/build.gradle.kts android/bench-contract android/app/build.gradle.kts
git commit -m "feat(android): add the contract between Muninn and Muninn Bench"
```

### Task 4: Muninn reads packages and picks the newest of each source

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/data/Catalog.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/data/Dataset.kt` (public `val GpuGroup.family: String`, moved from `session/Setup.kt`)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Setup.kt`
- Modify: `android/app/build.gradle.kts` (`implementation(project(":bench-contract"))`)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/NewestPackages.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/benchmark/NewestPackagesTest.kt`, `android/app/src/test/kotlin/io/github/theprismsystem/muninn/data/DataFormatTest.kt`

**Interfaces:**

- Consumes: `PackageRef` (Task 3); published `packages` (Task 2).
- Produces: `@Serializable data class DriverPackage(val name: String, val url: String, val sizeBytes: Long, val sha256: String?, val gpuFamilies: List<String>)`; `Release.packages: List<DriverPackage> = emptyList()`; `fun newestPackages(catalog: Catalog, group: GpuGroup): List<PackageRef>`.

- [ ] **Step 1: Write the failing tests.** In `DataFormatTest`, `theSampleCatalogListsPackages`: the site sample catalog's first `k11mch1` release has at least one package. In `NewestPackagesTest`, with a hand-built `Catalog`:
  - `takesTheNewestReleaseOfEachSourceForTheFamily`: two sources for `adreno-7xx`, each with two releases; the result is the newer release's packages, sources in catalog order.
  - `leavesOutSourcesNotBuiltForTheGroup`: a source with only `adreno-8xx` gives nothing for `ADRENO_740`.
  - `prefersAFullReleaseOverANewerPrerelease`, and `takesAPrereleaseWhenThatIsAllThereIs`.
  - `skipsAReleaseWithNoPackageForTheFamily`: the newest release's only package is `adreno-8xx`, so the next release's packages come back.
  - `leavesOutPackagesForOtherFamilies` within the chosen release.
  - `carriesUrlSizeAndDigest`: the `PackageRef` fields equal the package's, with `source` the source id and `release` the tag.

- [ ] **Step 2: Run them to see them fail**

Run: `android/gradlew -p android :app:testDebugUnitTest --tests '*NewestPackagesTest' --tests '*DataFormatTest'`
Expected: FAIL (compilation).

- [ ] **Step 3: Implement** the catalog fields, the moved `family` extension (Setup.kt uses it from `data`), and `newestPackages` (releases ordered by `Instant.parse(publishedAt)`, newest first).

- [ ] **Step 4: Run the Android tests**

Run: `scripts/check-android.sh test`
Expected: PASS, coverage at or above 80%.

- [ ] **Step 5: Commit**

```bash
git add android/app
git commit -m "feat(android): read driver packages and pick the newest per source"
```

### Task 5: Muninn Bench stores packages: download, verify, unpack

**Files:**

- Modify: `android/settings.gradle.kts` (`include(":bench")`)
- Create: `android/bench/build.gradle.kts`, `android/bench/proguard-rules.pro`, `android/bench/lint.xml` (copy of the app's)
- Create: `android/bench/src/main/AndroidManifest.xml`, `android/bench/src/main/res/` (the app's launcher icon mipmaps and `xml/data_extraction_rules.xml`, copied)
- Create: `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/DeviceOnly.kt` (the same annotation as the app's)
- Create in `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/`: `Download.kt`, `Unpack.kt`, `PackageStore.kt`
- Modify: `android/app/build.gradle.kts` (`kover(project(":bench"))`, and `annotatedBy` also names `io.github.theprismsystem.muninn.bench.DeviceOnly`), `scripts/check-android.sh` (its Gradle tasks already run in every module; check that lint, test and build cover `:bench`)
- Test in `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/`: `DownloadTest.kt`, `UnpackTest.kt`, `PackageStoreTest.kt`, `TestServer.kt` (serves byte arrays and redirects)

**Interfaces:**

- Consumes: `PackageRef`, `CheckOutcome` (Task 3).
- Produces:
  - `sealed interface DownloadResult { data class Downloaded(val sha256: String) ; data class Failed(val reason: String) }`; `fun download(url: String, into: File, maxBytes: Long, expectedSha256: String?, progress: (Long) -> Unit): DownloadResult`.
  - `@Serializable data class DriverMeta(val name: String? = null, val vendor: String? = null, val driverVersion: String? = null, val minApi: Int? = null, val libraryName: String)`.
  - `sealed interface UnpackResult { data class Unpacked(val meta: DriverMeta) ; data class Failed(val reason: String) }`; `fun unpack(zip: File, into: File, maxBytes: Long): UnpackResult`.
  - `interface Packages { fun prepare(ref: PackageRef, progress: (Long) -> Unit): Prepared; fun outcome(ref: PackageRef): CheckOutcome?; fun record(ref: PackageRef, outcome: CheckOutcome) }`, implemented by `class PackageStore(root: File, fetch: (url: String, into: File, maxBytes: Long, sha256: String?, progress: (Long) -> Unit) -> DownloadResult = ::download) : Packages`; `sealed interface Prepared { data class Ready(val dir: File, val libraryName: String, val sha256: String) ; data class Failed(val reason: String) }`.
  - Limits: `MAX_PACKAGE_BYTES = 256L shl 20`, `MAX_UNPACKED_BYTES = 1L shl 30`.

- [ ] **Step 1: Write the failing tests.**
  - `DownloadTest`: `savesTheBytesAndTheirSha256`; `followsARedirect` (302 to another path on the test server); `refusesBytesThatDontMatchTheDigest` (reason `"the download didn't match GitHub's SHA-256"`, file removed); `acceptsAPackageWithoutADigest` (expected `null`, returns the computed digest); `stopsPastTheSizeLimit` (reason `"the download is over 256 MB"` for `maxBytes = 256L shl 20`, using a small `maxBytes` in the test and the matching text); `reportsAnHttpError` (`"HTTP 404"`).
  - `UnpackTest`, with zips built by `ZipOutputStream` from hand-written bytes: `unpacksAZipWithMetaAtItsRoot`; `unpacksAZipWhoseFilesSitInOneFolder` (the folder is stripped); `refusesAnEntryThatEscapes` (`"../x.so"`, reason `"a file in the zip points outside its folder"`); `refusesAZipWithoutMetaJson` (`"the zip has no meta.json"`); `refusesMetaWithoutALibrary` (`"meta.json names no library"`); `refusesAMissingLibrary` (`"meta.json names vulkan.x.so, which the zip doesn't have"`); `stopsAZipThatUnpacksTooLarge` (`"the zip unpacks to more than 1 GB"`, small limit in the test with the matching text); `readsMetaFieldsItDoesntKnow` (extra keys ignored).
  - `PackageStoreTest`, with a fake `fetch` writing a test zip: `preparesAPackageIntoAFolderNamedByItsSha256`; `reusesAPreparedPackageWithTheSameDigest` (fetch called once across two `prepare` calls); `downloadsAgainWhenTheDigestChanges`; `keepsAnOutcomeForTheSameZip` and `forgetsTheOutcomeWhenTheZipChanges`; `anIndexThatDoesntParseStartsEmpty`.

- [ ] **Step 2: Run them to see them fail**

Run: `android/gradlew -p android :bench:testDebugUnitTest`
Expected: FAIL (compilation).

- [ ] **Step 3: Write the module and the store.** `build.gradle.kts`: plugins as the app's minus compose; `namespace` and `applicationId` `io.github.theprismsystem.muninn.bench`; `compileSdk`, `minSdk 33`, `targetSdk 36` as the app; debug `applicationIdSuffix = ".debug"`; `manifestPlaceholders["benchPermission"]` = `io.github.theprismsystem.muninn.permission.BENCH` plus `.debug` in debug; release minified with `proguard-rules.pro`; `packaging.jniLibs.useLegacyPackaging = true`; depends on `:bench-contract`, `kotlinx-serialization-json`, `kotlinx-coroutines-android`. Manifest: `INTERNET`, the `<permission android:protectionLevel="signature">` and `<uses-permission>` for `${benchPermission}`, an application with `allowBackup="false"`, the data extraction rules and the launcher icon (lint fails without them), and no activity yet. `download` uses `HttpURLConnection` streaming to `into` while hashing; `unpack` uses `java.util.zip.ZipFile`; `PackageStore` keeps `root/index.json` (id to sha256, library name and outcome), unpacks to `root/<sha256>/`, and downloads to `root/.partial/`.

- [ ] **Step 4: Run the tests and the Android checks**

Run: `scripts/check-android.sh lint && scripts/check-android.sh test && android/gradlew -p android :bench:assembleDebug`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/settings.gradle.kts android/bench android/app/build.gradle.kts scripts/check-android.sh
git commit -m "feat(bench): download, verify and unpack driver packages"
```

### Task 6: The load check in a fresh process

**Files:**

- Create: git submodule `android/third_party/libadrenotools` from `https://github.com/bylaws/libadrenotools` at `8fae8ce254dfc1344527e05301e43f37dea2df80`, with its own submodule initialised
- Create: `android/.clang-format`
- Create: `android/bench/src/main/cpp/CMakeLists.txt`, `android/bench/src/main/cpp/load_check.cpp`
- Create in `android/bench/src/main/kotlin/io/github/theprismsystem/muninn/bench/`: `LoadCheck.kt`, `CheckQueue.kt`, `CheckService.kt`, `VisitRunner.kt`, `BenchService.kt`
- Create: `android/bench/src/main/assets/third-party-notices.txt` (libadrenotools and liblinkernsbypass, both BSD-2-Clause, with their copyright lines)
- Modify: `android/bench/build.gradle.kts`, `android/bench/src/main/AndroidManifest.xml`, `android/bench/proguard-rules.pro`
- Modify: `.github/workflows/android.yml` and `.github/workflows/codeql.yml` (checkout `submodules: recursive`; CodeQL matrix gains `language: c-cpp`, `build-mode: none`), `.github/codeql/codeql-config.yml` (`paths-ignore: android/third_party`), `_typos.toml` and `.markdownlint-cli2.jsonc` (exclude `android/third_party`), `.github/repo-standards.json` (required check `analyze (c-cpp)`), `renovate.json` (`"git-submodules": { "enabled": true }`), `scripts/check-android.sh` (lint runs clang-format)
- Test in `android/bench/src/test/kotlin/io/github/theprismsystem/muninn/bench/`: `LoadCheckTest.kt`, `CheckQueueTest.kt`

**Interfaces:**

- Consumes: `Packages`, `PackageStore`, `Prepared` (Task 5); contract types (Task 3).
- Produces:
  - `object LoadCheck { fun parse(json: String): CheckOutcome }` (plain Kotlin), and `@DeviceOnly object NativeLoadCheck { external fun run(nativeLibDir: String, tmpDir: String, driverDir: String?, libraryName: String?): String }`, which loads `muninnbench` in its `init`, so JVM tests never touch the native library. The JSON is either `{"error": "<reason>"}` or the `DriverProperties` fields by name.
  - `class CheckQueue(store: Packages, canLoadCustom: Boolean, visit: suspend (dir: File?, libraryName: String?) -> CheckOutcome, report: (List<PackageState>) -> Unit)` with `suspend fun run(packages: List<PackageRef>)`.
  - `class VisitRunner(context: Context) { suspend fun check(dir: File?, libraryName: String?): CheckOutcome }`, marked `@DeviceOnly` (add the annotation class to the bench module, as in the app).
  - `@DeviceOnly BenchService`: exported, `android:permission="${benchPermission}"`, a `Messenger` answering `MSG_CHECK` (starts a queue unless one is running) and `MSG_STATE`, sending `MSG_REPORT` with `BenchJson.encode(BenchReport(...))` to the last `replyTo`. While a queue runs it has started itself with `startService`, and it calls `stopSelf` when the queue ends, so a check survives Muninn unbinding (an activity recreated on a display move or a config change).
  - `@DeviceOnly CheckService`: `android:process=":visit"`, not exported; one `MSG_RUN` per process, answered with the JSON, then `Process.killProcess(Process.myPid())`.

- [ ] **Step 1: Write the failing tests.**
  - `LoadCheckTest`: `anErrorIsAFailure` (`{"error":"vkCreateInstance returned -9"}` gives `Fails("vkCreateInstance returned -9")`); `propertiesAreALoad` (a hand-written JSON with Qualcomm's `driverId` 8 and `driverVersion` `(512L shl 22) or (676L shl 12) or 53`); `unreadableJsonIsAFailure` (`Fails("the load check answered with something unreadable")`).
  - `CheckQueueTest`, with an in-memory `Packages` fake and a scripted `visit`: `checksStockFirst`; `reportsEachPhaseInOrder` (`WAITING`, `DOWNLOADING`, `CHECKING`, `DONE` for a package); `reusesAnOutcomeForTheSameZip` (no visit); `aFailedDownloadFailsThePackage` (the store's reason becomes `Fails(reason)`); `aCrashedVisitFailsAndTheQueueGoesOn` (the visit returns `Fails("the driver crashed while loading")`, the next package is still checked); `customDriversNeedAnArm64Phone` (with `canLoadCustom = false` every package fails with `"custom drivers load only on an arm64 Adreno phone"` and nothing downloads).

- [ ] **Step 2: Run them to see them fail**

Run: `android/gradlew -p android :bench:testDebugUnitTest`
Expected: FAIL (compilation).

- [ ] **Step 3: Add libadrenotools and the native check.** `git submodule add https://github.com/bylaws/libadrenotools android/third_party/libadrenotools`, check out `8fae8ce254dfc1344527e05301e43f37dea2df80`, `git submodule update --init --recursive`. In `build.gradle.kts`: `ndkVersion = "30.0.16248370"`, `abiFilters += listOf("arm64-v8a", "x86_64")`, `externalNativeBuild.cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" }`, CMake arguments `-DADRENOTOOLS_DIR=${rootDir}/third_party/libadrenotools`, `cppFlags += "-std=c++20"`. `CMakeLists.txt` adds `adrenotools` with `add_subdirectory` and links it, with `MUNINN_ADRENOTOOLS` defined, on `arm64-v8a` only; the library is `muninnbench`, linked with `android log dl`. `load_check.cpp`:
  - stock (`driverDir` null): `dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL)`; custom: `adrenotools_open_libvulkan(RTLD_NOW | RTLD_LOCAL, ADRENOTOOLS_DRIVER_CUSTOM, tmpDir, nativeLibDir, driverDir + "/", libraryName, nullptr, nullptr)`; without `MUNINN_ADRENOTOOLS`, a custom check returns the arm64 error.
  - `vkCreateInstance` asking for Vulkan 1.3, the first physical device, `vkGetPhysicalDeviceProperties2` chained with driver, push-descriptor and graphics-pipeline-library properties, the device extensions, `vkGetPhysicalDeviceFeatures2` chained with the 1.1, 1.2 and 1.3 feature structs, then a device with one graphics queue, destroyed again.
  - `features` keys: `textureCompressionBC`, `textureCompressionASTC_LDR`, `shaderInt64`, `shaderFloat64`, `geometryShader`, `tessellationShader`, `multiDrawIndirect`, `shaderFloat16`, `descriptorIndexing`, `timelineSemaphore`, `bufferDeviceAddress`, `dynamicRendering`, `synchronization2`, `maintenance4`. `limits` keys: `maxPushDescriptors` (0 without the extension), `subgroupSize`, `maxBoundDescriptorSets`, `graphicsPipelineLibraryFastLinking` (0 or 1, 0 without the extension).
  - Each failing step returns `{"error": "<call> returned <VkResult>"}`, or `dlerror()` text when the library doesn't open.
  - `android/.clang-format`: `BasedOnStyle: LLVM`, `IndentWidth: 4`, `ColumnLimit: 120`.

- [ ] **Step 4: Write the Kotlin side** (`LoadCheck`, `NativeLoadCheck`, `CheckQueue`, `CheckService`, `VisitRunner`, `BenchService`) and the manifest entries. `VisitRunner` binds `CheckService` and links to its binder's death. Once the answer arrives it unbinds and waits for the death, so the next check gets a fresh process and Android can't restart the old one. It turns a death or disconnect without an answer into `Fails("the driver crashed while loading")`. After 60 seconds it kills the `:visit` process and returns `Fails("the driver didn't answer within 60 seconds")`. `canLoadCustom` is `"arm64-v8a" in Build.SUPPORTED_ABIS`. `tmpDir` is a fresh folder under `cacheDir` per visit. Proguard keeps `LoadCheck`'s native method.

- [ ] **Step 5: Wire up CI and formatting.** Add `submodules: recursive` to every `actions/checkout` in `android.yml` and in `codeql.yml`; the `c-cpp` CodeQL entry; `analyze (c-cpp)` to `repo-standards.json`'s required checks; `git-submodules` in Renovate. In `check-android.sh`, `step_lint` runs the NDK's `toolchains/llvm/prebuilt/linux-x86_64/bin/clang-format --dry-run --Werror` over the files `find android/bench/src/main/cpp -name '*.cpp' -o -name '*.h'` lists, installing `ndk;30.0.16248370` with the SDK's `sdkmanager` when it's missing. Exclude `android/third_party` from typos, markdownlint and CodeQL.

- [ ] **Step 6: Run the checks**

Run: `scripts/check-android.sh all`
Expected: PASS, with both APKs built for both ABIs.

- [ ] **Step 7: Commit**

```bash
git add .gitmodules android .github renovate.json scripts/check-android.sh
git commit -m "feat(bench): load-check each driver package in a fresh process"
```

### Task 7: Muninn asks Muninn Bench, and Debug info shows the packages

**Files:**

- Modify: `android/app/build.gradle.kts` (`buildConfigField` `BENCH_PACKAGE`; `manifestPlaceholders` `benchPackage`, `benchPermission`, with `.debug` in debug)
- Modify: `android/app/src/main/AndroidManifest.xml` (the same `<permission>`, `<uses-permission>`, and `<package android:name="${benchPackage}" />` in `<queries>`)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/BenchConnection.kt` (`@DeviceOnly`)
- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/benchmark/BenchStatus.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/DebugReport.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/ui/screens/DebugScreen.kt`, `android/app/src/main/kotlin/io/github/theprismsystem/muninn/MainActivity.kt`, `android/app/src/main/res/values/strings.xml`
- Modify: `CLAUDE.md`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/app/DebugReportTest.kt`, `android/app/src/test/kotlin/io/github/theprismsystem/muninn/benchmark/BenchStatusTest.kt`

**Interfaces:**

- Consumes: `newestPackages` (Task 4); `BenchJson`, `BenchReport`, `PackageState`, `vulkanVersionText` and the message constants (Task 3).
- Produces:
  - `sealed interface BenchStatus { data object NotInstalled; data object Connecting; data class Connected(val report: BenchReport); data class Failed(val reason: String) }` and `fun statusOf(reportJson: String): BenchStatus` (contract check included).
  - `class BenchConnection(context: Context, benchPackage: String) { val status: StateFlow<BenchStatus>; fun check(packages: List<PackageRef>); fun close() }`.
  - `fun benchLines(status: BenchStatus): List<DebugLine>`, and `DebugTools` gains `val bench: BenchTools?`, where `class BenchTools(val status: StateFlow<BenchStatus>, val check: (List<PackageRef>) -> Unit)`.

- [ ] **Step 1: Write the failing tests.**
  - `BenchStatusTest`: `aReportIsConnected`; `aContractMismatchSaysSo`: a report with `contractVersion = 2` gives `Failed("Muninn Bench is newer than this Muninn: update Muninn")`, and one with `0` gives `Failed("Muninn Bench is older than this Muninn: update Muninn Bench")`; `anUnreadableReportFails` (`Failed("Muninn Bench sent a report this Muninn can't read")`).
  - `DebugReportTest`, `benchLines`:
    - `NotInstalled`: `[DebugLine("Muninn Bench", "not installed")]`.
    - `Connecting`: `[DebugLine("Muninn Bench", "connecting")]`.
    - `Failed("x")`: `[DebugLine("Muninn Bench", "x")]`.
    - `Connected` with no packages: `DebugLine("Muninn Bench", "version 0.0.0")` and `DebugLine("Driver packages", "none checked yet")`.
    - Connected with stock loading Qualcomm 512.676.53, Vulkan 1.3.128, 113 extensions: `DebugLine("stock", "loads: Qualcomm Technologies Inc. Adreno Vulkan Driver, Vulkan 1.3.128, driver 512.676.53, 113 extensions")`.
    - A package downloading 12,582,912 of 41,943,040 bytes: `DebugLine("k11mch1 v26.0.0_R8 Turnip_v26.0.0_R8.zip", "downloading, 12.0 of 40.0 MB")`.
    - Checking: `"checking"`; waiting: `"waiting"`; failed: `"fails: the zip has no meta.json"`.

- [ ] **Step 2: Run them to see them fail**

Run: `android/gradlew -p android :app:testDebugUnitTest --tests '*DebugReportTest' --tests '*BenchStatusTest'`
Expected: FAIL (compilation).

- [ ] **Step 3: Implement `statusOf`, `benchLines` and `BenchConnection`.** `statusOf` reads `contractVersion` from the JSON before the full decode, as `DataFormat` does, so a newer report with a new shape still says which side is older. On a disconnect the connection goes back to `Connecting` and sends `MSG_STATE` again once rebound; the check itself keeps running in Muninn Bench (Task 6). The connection binds `Intent().setClassName(benchPackage, BENCH_SERVICE)` and reports `NotInstalled` when the package isn't installed. It sends `MSG_STATE` on connect and passes each `MSG_REPORT` through `statusOf`. MainActivity owns it for the activity's life and closes it in `onDestroy`, so a check keeps running while the owner moves around the app.

- [ ] **Step 4: Add the section and the button, through the impeccable skill** (refinement in the established Splits Board world, Operate mode, the Debug info screen). The "Driver packages" section sits after "Frame capture", rebuilt as the status flow changes. A "Check drivers" `TonalButton` follows Copy and Share in the title row and calls `check(newestPackages(catalog, state.group))`; with no catalog it does nothing. String: `check_drivers` = "Check drivers".

- [ ] **Step 5: Run the checks**

Run: `scripts/check-android.sh all`
Expected: PASS, coverage at or above 80%.

- [ ] **Step 6: Try it on the emulator.** Start `muninn-thor` as CLAUDE.md describes, install both debug APKs, open Data > Debug info and press Check drivers. Expected: "Muninn Bench" shows its version; stock loads (SwiftShader, Vulkan 1.3 or higher); every package fails with "custom drivers load only on an arm64 Adreno phone" without downloading.

- [ ] **Step 7: Try it on the Thor**, only when it's awake and no game is in front (check `topResumedActivity` and `mWakefulness` first). Install both debug APKs, open Debug info and press Check drivers. Expected: stock loads as Qualcomm 512.676.53; the newest package of each source downloads and loads, matching the Recompa load results (Qualcomm 840 loads despite claiming API 35). Note any package that fails and why for the PR. If the Thor isn't free, say so in the PR and leave this step for the maintainer.

- [ ] **Step 8: Update CLAUDE.md** (through the humanizer skill): the layout table and the `android/` paragraph describe Muninn Bench, `:bench-contract`, the libadrenotools submodule (`git submodule update --init --recursive` after cloning) and the Debug info section; `scoring releases` lists packages.

- [ ] **Step 9: Commit**

```bash
git add android/app CLAUDE.md
git commit -m "feat(android): check driver packages from Debug info through Muninn Bench"
```
