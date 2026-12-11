# Muninn app results implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Android app shows the published results on the Thor: consoles, a player's
answer and splits, one game's drivers, and the focused driver's graph on the bottom
screen, from the nightly dataset cached for offline use.

**Architecture:** Kotlin data classes read `dataset.json` and `catalog.json` with
kotlinx.serialization. Pure Kotlin in `results/` ports the site's view rules
(`site/src/lib/view.ts`, `names.ts`, `format.ts`, `graph.ts`) and is tested against the
site's own fixtures, so both surfaces show the same views from the same data. A
`MuninnViewModel` holds the data state, a hand-rolled back stack and the settings; thin
Compose screens render it in the Splits Board world, and a `Presentation` puts the driver
panel on the bottom screen.

**Tech Stack:** Kotlin 2.4, Jetpack Compose (BOM 2026.12.00), Material 3,
kotlinx.serialization JSON, kotlinx.coroutines (with `-test`), AndroidX Lifecycle
ViewModel for Compose, `HttpURLConnection`, JUnit 4 with kotlin-test, Kover, ktlint,
detekt, Android Lint. Fonts: Archivo and Azeret Mono variable TTFs (OFL).

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (Terms, What people see,
Names and addresses, Architecture). Design: `DESIGN.md`, `PRODUCT.md`,
`.impeccable/surfaces/android.md`, mockups `.impeccable/mocks/source/AppConsoles.dc.html`,
`AppResults.dc.html` and `AppGame.dc.html`.

## Global Constraints

- Kotlin, Jetpack Compose, min SDK 33, target SDK 36, compile SDK 37.2, JDK 17. Application
  ID `io.github.theprismsystem.muninn`; debug adds `.debug`. Neither changes.
- "The app and the site show the same views from the same dataset." The Kotlin view rules
  match `site/src/lib/view.ts`; their tests assert the site tests' values for
  `site/fixtures/sample`, which the app reads in place (never copied).
- "The app reads the same published dataset and caches it for offline use." It fetches
  `https://muninn-thor.theprismsystem965.workers.dev/data/dataset.json` and `catalog.json`
  and writes nothing anywhere but its own cache.
- Three devices is `dataset.config.minDevices` and the margin is `config.recommendMargin`,
  never literals.
- DESIGN.md's named rules hold: One Job, Gold Is Earned, Arrow And Sign (U+2212 for
  minus), Measured In Mono, Size Is Hierarchy, Seams Not Shadows. No cards, no progress
  bars, no uppercase labels. Dark only. Best, ahead, behind, glitch and focus live in a
  `SplitsColors` CompositionLocal; behind-red is never the Material `error` role.
- Controller first: every control is reachable with the D-pad with the blue focus state
  visible, the legend lists only live actions, touch works everywhere, text is in sp, and
  System Back always works.
- Release builds carry no sample data. Debug builds read the site's sample by default,
  tagged "Sample data", and can switch to live data.
- Anything that decides lives in a tested class. Composables and `@DeviceOnly` adapters
  hold no logic (Kover leaves them out). Kover at 80% of lines; ktlint, detekt and
  Android Lint fail on any warning. Ports stay inside detekt's default limits
  (`ReturnCount`, `TooManyFunctions`, `CyclomaticComplexMethod`): split files and use
  `when` expressions rather than copying early returns.
- All copy follows the humanizer rules: plain, sentence case, no em or en dashes. Missing
  numbers read "n/a".
- All visual work goes through the impeccable skill: read its craft floor before UI edits
  and check every screen rendered on the `muninn-thor` emulator (top 960 x 540 dp, bottom
  620 x 540 dp) before its task commits.
- Out of scope: recording, Shizuku, typed entry and submission (plan 6, which adds the
  rail's Record item), raw-data downloads, a light scheme.

## Review Focus

1. No network on first launch: a message with "Try again", never an endless spinner. With
   a cache, an offline launch shows the cached results and the Data screen says when they
   were last checked. Task 4 and Task 5 tests.
2. A dataset from a newer scoring format, or JSON cut off mid-download: the cache stays,
   the app says it needs updating or that the download failed, and nothing crashes. Task 4
   tests.
3. The last viewed player gone from the new dataset, or a GPU group switch where the
   player has no result: the app opens that group's consoles list. Task 5 tests.
4. The system font at 130% on the fixed 960 x 540 canvas: long driver names wrap or
   ellipsize and the readout never clips. Task 7's rendered check.
5. A device that isn't a Thor, or a Thor with no second display: the group defaults to
   Adreno 740 with "Change device" offered, and Y opens the game list on the top screen.
   Task 5 detector tests and Task 8's single-display check.

---

### Task 1: Read the published data

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/data/Dataset.kt`,
  `data/Catalog.kt`, `data/DataFormat.kt`; test `data/DataFormatTest.kt`
- Modify: `android/gradle/libs.versions.toml`, `android/build.gradle.kts`,
  `android/app/build.gradle.kts`

**Interfaces:**

- Produces (package `io.github.theprismsystem.muninn.data`):
  - `enum class GpuGroup(val id: String) { ADRENO_740("adreno-740"), ADRENO_650("adreno-650") }`,
    serialized by `id`.
  - `@Serializable` classes mirroring `shared/src/dataset/schema.ts` and
    `publishedCatalogSchema` field for field, with JSON names unchanged: `Dataset`,
    `ScoringConfig`, `RunScoreWeights`, `PlayerResult`, `DriverSummary`, `GameResult`
    (`game`, `drivers`), `GameDriverResult`, `Catalog`, `ConsoleEntry`, `PlayerEntry`,
    `PlayerKind { EMULATOR, NATIVE_PORT }` (`emulator`, `native-port`), `CustomDrivers`,
    `DriverSource`, `ThorModel`, `CatalogGame`, `Release`. Percents and frame rates are
    `Double?`, counts `Int`, timestamps `String`.
  - `sealed interface Recommendation` with `data class UseDriver(val driver: String)`,
    `data object Stock`, `data object NotRanked`, discriminated by `kind` (`driver`,
    `stock`, `none`).
  - `data class ResultsData(val dataset: Dataset, val catalog: Catalog)` with
    `fun result(group: GpuGroup, console: String, player: String): PlayerResult?`.
  - `object DataFormat { const val SUPPORTED_FORMAT_VERSION = 1; fun parseDataset(text: String): Dataset; fun parseCatalog(text: String): Catalog }`
    using `Json { ignoreUnknownKeys = true; classDiscriminator = "kind" }`.
  - `class NewerFormatException(val version: Int)` and `class BadDataException(cause: Throwable)`.

- [ ] **Step 1:** Add the `org.jetbrains.kotlin.plugin.serialization` plugin (Kotlin's
      version) and `kotlinx-serialization-json` at its latest stable release to the
      version catalog and the app. Add `../../site/fixtures` as a test resources directory
      and as a debug assets directory, so tests and debug builds read `sample/` and
      `empty/` from the site in place.
- [ ] **Step 2: Write the failing tests** in `DataFormatTest`. A test-only
      `Json { classDiscriminator = "kind" }` keeps unknown keys an error, so parsing the
      fixtures strictly proves the Kotlin classes cover every field the TypeScript schema
      writes.
  - `parsesTheSampleDatasetStrictly`: 7 results; the first is `ADRENO_740`, `switch`,
    `eden-duo`, `UseDriver("k11mch1@v26.1.0")`; `config.minDevices == 3`.
  - `parsesTheSampleCatalogStrictly`: 4 consoles, 4 players, 37 games;
    `releases["k11mch1"]!![0].url ==
"https://github.com/K11MCH1/AdrenoToolsDrivers/releases/tag/v26.1.0"`.
  - `parsesTheEmptyDataset`: `results` is empty.
  - `ignoresFieldsItDoesNotKnow`: the sample with an extra top-level key and an extra key
    in one driver summary parses through `DataFormat.parseDataset`.
  - `refusesANewerFormat`: `formatVersion` 2 throws `NewerFormatException(2)`. The version
    is read from the JSON object before the full decode, so a newer format with a changed
    shape still reports its version.
  - `refusesDataCutOffMidway`: the sample's first half throws `BadDataException`.
- [ ] **Step 3:** Run `cd android && ./gradlew testDebugUnitTest --tests '*DataFormatTest'`.
      Expected: FAIL, the classes don't exist.
- [ ] **Step 4:** Implement the classes and `DataFormat`.
- [ ] **Step 5:** Run the same command. Expected: PASS. Then `scripts/check-android.sh lint`.
- [ ] **Step 6: Commit** `feat(android): read the published dataset and catalog`.

### Task 2: Formats, names and the graph layout

**Files:**

- Create: `results/Format.kt`, `results/Names.kt`, `results/DeltaGraph.kt` (package
  `io.github.theprismsystem.muninn.results`); tests `FormatTest.kt`, `NamesTest.kt`,
  `DeltaGraphTest.kt`

**Interfaces:**

- Consumes: Task 1's `Catalog`, `GpuGroup`, `PlayerKind`.
- Produces:
  - `enum class Trend { AHEAD, BEHIND, EVEN }`, `data class Delta(val text: String, val trend: Trend)`
  - `fun formatDelta(fraction: Double, digits: Int): Delta`, `fun formatNumber(value: Double?, digits: Int): String`.
    Both round like JavaScript's `toFixed`: `BigDecimal(value).setScale(digits,
RoundingMode.HALF_UP).toPlainString()` on the exact binary value, never
    `String.format`, which rounds 0.15 up and follows the device locale ("14,2").
  - `fun plural(count: Int, word: String): String`, `fun percentText(fraction: Double): String`
  - `fun formatUpdated(generatedAt: String, zone: ZoneId): String`: the build time in the
    device's zone, as "updated 11 Dec 2026, 03:00". Month names from `Locale.US`.
  - `data class DriverName(val label: String, val short: String, val releaseUrl: String?, val repository: String?)`
    and extension functions on `Catalog`: `driverName(driver)`, `consoleName(id)`,
    `playerOf(id): PlayerName(name, kind: PlayerKind?)`, `gameTitle(id)`,
    `groupLabel(group)`, `gpuName(group)`, plus `familyName("adreno-8xx") == "Adreno 8xx"`.
  - `data class GraphPoint(val number: Int, val percent: Double?, val best: Boolean)` and
    `fun deltaGraph(points: List<GraphPoint>, width: Float, height: Float, pad: GraphPadding): GraphLayout`
    with `stockY`, the plot box, `gridlines: List<Gridline(y, label)>`,
    `ticks: List<Tick(x, label)>` and `points: List<PlottedPoint(x, y, trend, best)>`.
    Line and area are drawn from `points` and `stockY`; there are no path strings.

- [ ] **Step 1: Write the failing tests.** Port every case in
      `site/src/lib/format.test.ts`, `names.test.ts` and `graph.test.ts` with the same
      inputs and expected values, except: `formatUpdated` takes a zone (for
      `2026-12-11T03:07:00.000Z`, `UTC` gives "updated 11 Dec 2026, 03:07" and
      `Europe/Berlin` gives "updated 11 Dec 2026, 04:07"),
      and geometry asserts coordinates to 0.1 rather than path strings. Add
      `familyName` for `adreno-6xx`, `adreno-7xx` and `adreno-8xx`, and rounding cases
      that pin `toFixed`: `formatNumber(0.15, 1) == "0.1"`, `formatNumber(0.25, 1) ==
    "0.3"`, and `formatDelta(0.142, 1)` under `Locale.GERMANY` still "+14.2%".
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests '*.results.*'`. Expected: FAIL.
- [ ] **Step 3:** Implement the three files as ports of the TypeScript, keeping its named
      constants (`STEP`, `MAX_INTERVALS = 5`, `ROW_DIGITS = 1`, `CELL_DIGITS = 0`).
- [ ] **Step 4:** Run again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): format deltas, name drivers and lay out the graph`.

### Task 3: The result views

**Files:**

- Create: `results/Views.kt`, `results/DriverPanel.kt`; tests `ViewsTest.kt`,
  `DriverPanelTest.kt`

**Interfaces:**

- Consumes: Tasks 1 and 2.
- Produces, with the site's names and rules for everything they share:
  - `fun homeView(data: ResultsData, group: GpuGroup): List<ConsoleSection>`, each section
    `(console, name, players: List<PlayerRow(player, name, kind, line, delta, best)>)`.
  - `fun playerView(data: ResultsData, result: PlayerResult, zone: ZoneId): PlayerView`
    with `consoleName`, `gpu`, `groupLabel`, `name`, `kind`, `tabs: List<Tab(player,
name, kind, current)>`, `meta`, `splits`, `unranked: List<UnrankedRow>`, `readout`,
    `columns`, `games`, `graphs`, `selected`, `devices`, `updated`.
  - `fun gameView(data: ResultsData, result: PlayerResult, game: String, zone: ZoneId): GameView`
    with `breadcrumb`, `title`, `meta`, `rows`, `unranked`, `readout`, `updated`.
  - `fun driverPanel(data: ResultsData, view: PlayerView, driver: String): DriverPanel(heading, sourceLine: String?, releaseUrl: String?, graph: List<GraphPoint>?, games: List<PanelGame(number, game, title, delta: Delta?, best)>, note: String?)`
  - `SplitRow`, `Readout`, `Column`, `GameRow`, `GameCell`, `GameDriverRow` as in
    `view.ts`. No hrefs, link previews or group links: the app navigates by ids.

App-only rules (from DESIGN.md's split row and the mockups):

- `UnrankedRow(driver, label, caption, delta: Delta?)` replaces the site's note. Captions:
  not for this GPU gives "built for Adreno 8xx, not ranked here" (the source's families
  through `familyName`, joined with " and "; "built for a different GPU, not ranked here"
  when the source is unknown); short of devices gives "needs 1 more device"; otherwise
  "not ranked yet". The delta is the driver's percent when there is one, drawn muted.
- `PlayerView.meta`: "Splits against stock · Vulkan · 30 games · 7 devices". "Vulkan" is a
  constant, as on the site: custom drivers only apply to Vulkan, so every result is.
- Games sort by title with `Collator.getInstance(Locale.ROOT)`, matching the site's
  `localeCompare`; a test with "Ōkami" and "Zelda" pins it.
- `GameView.breadcrumb`: "Switch · Eden Duo · Adreno 740"; `meta`: "Vulkan · 5 devices"
  (the most devices behind one driver in the game).
- `driverPanel` for a ranked custom driver: heading is its label, `sourceLine`
  "K11MCH1/AdrenoToolsDrivers · release v26.1.0", `graph` its series, `games` the player's
  numbered games with that driver's cell delta and best flag. For stock: heading "Stock",
  no source, no graph, note "The Thor's built-in driver. Every lead is measured against
  it." For an unranked driver: no graph, note "Not ranked yet: " plus its caption. Every
  panel lists all the player's numbered games, so picking always has rows; stock and
  unranked panels show them with no delta.

- [ ] **Step 1: Write the failing tests.** Port every case in `site/src/lib/view.test.ts`
      that doesn't assert an href, preview, `consoleHref` or `groupLinks`, with the same
      fixture and the same expected values (Eden Duo's readout "Use K11MCH1 AdrenoTools
      drivers v26.1.0", "+14.2%", "Faster than stock in all 30 games, backed by 6 devices.";
      splits `[K, P, stock, W]`; Xenoblade's game readout "Use Mr. Purple Turnip T22";
      the thrown message for a recommendation its drivers don't list). Replace the
      unranked-note cases with `UnrankedRow` cases giving "built for Adreno 8xx, not ranked
      here" for whitebelyash and "needs 1 more device" for T21. Add `meta`, `breadcrumb`
      and the three `driverPanel` kinds above.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests '*ViewsTest' --tests '*DriverPanelTest'`.
      Expected: FAIL.
- [ ] **Step 3:** Implement as a port of `view.ts`, keeping its helpers (`isRanked`,
      `recommendedSummary`, `rankedOrder`, `gameDevices`, `gameBest`) and their comments.
- [ ] **Step 4:** Run again, then `scripts/check-android.sh test`. Expected: PASS, Kover
      at or above 80%.
- [ ] **Step 5: Commit** `feat(android): turn the dataset into the result views`.

### Task 4: Fetch and cache the data

**Files:**

- Create: `data/Fetcher.kt`, `data/LiveSource.kt`, `data/SampleSource.kt`,
  `data/AssetSampleReader.kt` (`@DeviceOnly`); tests `UrlConnectionFetcherTest.kt`,
  `LiveSourceTest.kt`, `SampleSourceTest.kt`
- Modify: `android/app/src/main/AndroidManifest.xml` (INTERNET permission), version
  catalog and app dependencies (`kotlinx-coroutines-android`, `kotlinx-coroutines-test`)

**Interfaces:**

- Produces:
  - `sealed interface FetchResult { data class Fetched(bytes: ByteArray, etag: String?); data object NotModified; data class Failed(reason: String) }`
  - `fun interface Fetcher { fun get(url: String, etag: String?): FetchResult }` and
    `class UrlConnectionFetcher(connectTimeoutMs: Int = 10_000, readTimeoutMs: Int = 30_000, maxBytes: Int = 32 shl 20) : Fetcher`.
  - `enum class Failure { UNREACHABLE, NEWER_FORMAT, BAD_DATA }`
  - `sealed interface RefreshResult { data class Updated(data: ResultsData); data object Unchanged; data class Failed(failure: Failure) }`
  - `class LiveSource(fetcher: Fetcher, cacheDir: File, baseUrl: String, clock: Clock, io: CoroutineDispatcher = Dispatchers.IO)` with
    `fun cached(): ResultsData?`, `suspend fun refresh(): RefreshResult` and
    `fun lastChecked(): Instant?`.
  - `const val DATA_URL = "https://muninn-thor.theprismsystem965.workers.dev/data/"`
  - `fun interface SampleReader { fun read(name: String): String }` and
    `class SampleSource(reader: SampleReader) { fun load(): ResultsData }` reading
    `sample/dataset.json` and `sample/catalog.json`.

Rules: `refresh` fetches both files with their stored ETags and replaces the cache only
when both parse. A file that answers 304 counts as its cached copy, so one 304 and one
200 parse the cached and the new file together; two 304s give `Unchanged`. Each file is written
to a temporary file and renamed into place. A failed or refused refresh leaves the cache
untouched. `lastChecked` is the time of the last refresh that reached the server.

- [ ] **Step 1: Write the failing tests.** `UrlConnectionFetcherTest` runs a JDK
      `com.sun.net.httpserver.HttpServer` on a free port serving the sample files with an
      ETag: a first get returns `Fetched` with the ETag; a get with that ETag returns
      `NotModified`; a 500 returns `Failed`; a body over `maxBytes` returns `Failed`; a
      closed port returns `Failed`. `LiveSourceTest` uses the same server and a temp dir:
  - `cachesBothFilesWhenBothParse`, then a new `LiveSource` on the same dir reads them back
    through `cached()`.
  - `reportsUnchangedOnNotModified`, and `lastChecked` moves to the clock's time.
  - `keepsTheCacheWhenTheCatalogFails` (dataset 200, catalog 404 gives
    `Failed(UNREACHABLE)` and the old cache).
  - `keepsTheCacheForANewerFormat` (`Failed(NEWER_FORMAT)`).
  - `keepsTheCacheForBrokenJson` (`Failed(BAD_DATA)`).
  - `readsNoCacheFromAHalfWrittenFile`: a leftover temporary file is ignored.
  - `SampleSourceTest` loads the fixtures through a reader over test resources.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests '*.data.*'`. Expected: FAIL.
- [ ] **Step 3:** Implement. `refresh` runs on the injected `io` dispatcher; tests pass
      the test dispatcher. `AssetSampleReader` only opens `context.assets`.
- [ ] **Step 4:** Run again. Expected: PASS. Then `scripts/check-android.sh lint`.
- [ ] **Step 5: Commit** `feat(android): fetch the nightly data and keep it for offline use`.

### Task 5: App state, navigation and settings

**Files:**

- Create: `app/Screen.kt`, `app/AppState.kt`, `app/MuninnViewModel.kt`, `app/Keys.kt`,
  `app/GpuGroupDetector.kt`, `app/Settings.kt`, `app/SharedPrefsSettings.kt`
  (`@DeviceOnly`) in package `io.github.theprismsystem.muninn.app`; tests
  `MuninnViewModelTest.kt`, `KeysTest.kt`, `GpuGroupDetectorTest.kt`
- Create (source sets): `src/debug/kotlin/.../app/SampleSources.kt` returning
  `SampleSource(AssetSampleReader(context))` and `src/release/kotlin/.../app/SampleSources.kt`
  returning null. AGP 9 generates no `BuildConfig`, so the build type picks the file.
- Modify: version catalog and app dependencies (`lifecycle-viewmodel-compose`,
  `lifecycle-runtime-compose`)

**Interfaces:**

- Consumes: Tasks 1 to 4.
- Produces:
  - `sealed interface Screen { data class Consoles(val console: String?); data class Player(val console: String, val player: String); data class Game(val console: String, val player: String, val game: String); data object Device; data object Data; data class Games(val console: String, val player: String, val driver: String) }`.
    `Games` is the driver panel on the top screen, for a device with no second display.
  - `sealed interface DataState { data object Loading; data class Ready(val data: ResultsData, val sample: Boolean, val lastChecked: Instant?, val failure: Failure?); data class Failed(val failure: Failure) }`
  - `data class AppState(val data: DataState, val group: GpuGroup, val stack: List<Screen>, val focusedDriver: String?, val picking: Int?, val bottomScreen: Boolean, val useSample: Boolean)`.
    `stack` is never empty.
  - `sealed interface Action`: `Open(screen)`, `Back`, `SelectConsole(console)`,
    `RailResults`, `RailData`,
    `PreviousPlayer`, `NextPlayer`, `PreviousGame`, `NextGame`, `ToConsoles`,
    `FocusDriver(driver)`, `StartPicking`, `MovePick(by: Int)`, `ChoosePick`,
    `ChooseGroup(group)`, `Refresh`, `UseSample(on)`, `BottomScreen(attached)`.
  - `class MuninnViewModel(live: LiveSource, sample: SampleSource?, settings: Settings, detected: GpuGroup?, zone: ZoneId) : ViewModel`
    with `val state: StateFlow<AppState>` and `fun act(action: Action)`. `sample` is null
    in release builds.
  - `fun keyAction(keyCode: Int, state: AppState): Action?` for `KEYCODE_BUTTON_L1`,
    `_R1`, `_X`, `_Y` and, while picking, the D-pad and `_A`. B and Back stay with the
    system's Back handling. X, Y, L1 and R1 are always consumed, live or not, because
    `Generic.kcm` falls back X to `DPAD_CENTER` and Y to `BACK`.
  - `data class Hint(val key: String, val label: String)` and
    `fun hints(state: AppState): List<Hint>`: the legend, listing only live actions. A
    test walks every screen and checks that each hint's key maps to an action through
    `keyAction` (A and B excepted, which Compose and Back handle).
  - `fun detectGroup(socModel: String): GpuGroup?`: `SM8550` gives `ADRENO_740`, `SM8250`
    gives `ADRENO_650`, anything else null.
  - `interface Settings` with `group: GpuGroup?`, `lastViewed: Pair<String, String>?`
    (console and player) and `useSample: Boolean?`; `InMemorySettings` for tests.

Rules:

- Start: `Loading`, then the cache (or the sample) as `Ready`, then a live refresh in the
  background. No cache and a failed refresh gives `Failed`. A refresh failure with data on
  screen keeps it and sets `Ready.failure`.
- The group is the saved choice, else the detected group, else `ADRENO_740`.
- The app opens on the last player viewed: the stack is
  `[Consoles(console), Player(console, player)]` when that result exists in the group,
  else `[Consoles(null)]`. Opening a player saves it.
- `ChooseGroup` saves the group and opens the player under the `Device` screen (the
  top `Player`, or the `Game` screen's player) in that group when it has a result there,
  else that group's `[Consoles(null)]`.
- `Back` pops; on a one-screen stack the system finishes the activity.
- `SelectConsole` replaces the top `Consoles` screen's console. `ToConsoles` (X) replaces
  the stack with `[Consoles(console)]` for the current console.
- `RailData` opens `Data` unless it is already on top; `RailResults` pops back to the
  last screen under it that isn't `Data`. `Refresh` runs a live refresh ("Try again" and
  "Check now").
- Opening a player or game focuses its first split row's driver; `FocusDriver` follows
  the D-pad from there.
- `PreviousPlayer` and `NextPlayer` replace the top screen with the console's previous or
  next tab and stop at the ends; `PreviousGame` and `NextGame` do the same through the
  player's numbered games.
- `StartPicking` opens `Games` when `bottomScreen` is false, else sets `picking = 0`;
  `MovePick` clamps; `ChoosePick` opens that game and clears `picking`; `Back` while
  picking only clears `picking`.
- `Failed(NEWER_FORMAT)` offers no retry; the status screen says the data needs a newer
  version of Muninn and links the releases page.
- `UseSample` exists only when `sample` isn't null.

- [ ] **Step 1: Write the failing tests** for each rule above, with a `LiveSource` over a
      temp dir and a fake `Fetcher`, `InMemorySettings` and `StandardTestDispatcher`.
      Include: `opensTheConsolesWhenTheLastPlayerIsGone`,
      `opensTheSamePlayerInTheOtherGroup`, `opensTheOtherGroupsConsolesWithoutACounterpart`,
      `showsAFailureWhenOfflineWithNoCache`, `keepsCachedResultsWhenTheRefreshFails`,
      `picksOnTheTopScreenWithoutABottomScreen`, `backCancelsAPick`, `stopsAtTheLastPlayer`,
      `defaultsToAdreno740OnAnUnknownChip`, `consumesXAndYWhenNotLive` and the
      hints-and-keys walk. Set `Dispatchers.setMain` to the test dispatcher.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests '*.app.*'`. Expected: FAIL.
- [ ] **Step 3:** Implement. The view model computes views lazily from the state and
      holds no Android types; `act` hands each action to its own small handler.
- [ ] **Step 4:** Run again, then `scripts/check-android.sh test`. Expected: PASS, Kover
      at or above 80%.
- [ ] **Step 5: Commit** `feat(android): keep the results state, the back stack and settings`.

### Task 6: The Splits Board theme and the consoles screen

**Files:**

- Create: `ui/theme/Tokens.kt`, `ui/theme/Color.kt`, `ui/theme/Type.kt`,
  `ui/theme/Theme.kt`; `ui/components/` (`Delta.kt`, `SplitRow.kt`, `Rail.kt`,
  `TitleRow.kt`, `Legend.kt`, `Tags.kt`, `Buttons.kt`); `ui/screens/MuninnApp.kt`,
  `ui/screens/ConsolesScreen.kt`, `ui/screens/StatusScreen.kt`;
  `res/font/archivo.ttf`, `res/font/azeret_mono.ttf`,
  `assets/licenses/archivo-OFL.txt`, `assets/licenses/azeret-mono-OFL.txt`
- Modify: `MainActivity.kt`, `android/config/detekt.yml`, `res/values/strings.xml`

**Interfaces:**

- Consumes: `MuninnViewModel`, `AppState`, `keyAction`, `homeView`.
- Produces: `MuninnTheme { }`, `LocalSplitsColors`, the type styles named as in
  DESIGN.md (`readout`, `largeDelta`, `headline`, `screenTitle`, `title`, `splitName`,
  `delta`, `body`, `label`, `caption`, `typeTag`, `keyCap`), the spacing and row-height
  tokens, and the components later tasks reuse: `Delta(delta, size, best, muted)`,
  `SplitRowFrame` (unboxed row with the focused fill and border), `Rail`, `TitleRow`,
  `Legend(hints)`, `TypeTag`, `SampleTag`, `GlitchFlag`, `TonalButton`, `PrimaryButton`.

- [ ] **Step 1:** Run the impeccable skill for a build from the approved comps in the
      established world (`AppConsoles.dc.html` for this task), and read its craft floor
      before the first UI edit.
- [ ] **Step 2:** Fetch the Archivo (`wdth,wght`) and Azeret Mono (`wght`) variable TTFs
      and their `OFL.txt` from `google/fonts` at one pinned commit; name the commit in the
      commit message. Map the colors from DESIGN.md's front matter and its Material 3
      mapping. Set detekt's `MagicNumber` to ignore property declarations, so tokens are
      named once in `Tokens.kt` and screens use them, and exclude the `ui.theme` package
      from Kover: its top-level values are design tokens, not logic. Components declare no
      top-level values of their own.
- [ ] **Step 3:** Build `MuninnApp`: the 84 dp rail (Results, Data), the title row, the
      current screen and the legend; `BackHandler` enabled while the stack has more than
      one screen; key events through `keyAction`. `ConsolesScreen` follows the comp:
      console list on the left with player counts, the focused console's players with
      their line and delta on the right, the "Missing a player?" note, "Change device",
      the sample tag, and the legend from `hints(state)`. `StatusScreen` shows loading, `Failed` with "Try again", and the empty
      dataset's "No results yet. The first ones appear the night after someone records a
      session." `MuninnApp` handles every `Screen`; the screens Tasks 7 and 8 build show
      only the title row until then. `MainActivity` builds the dependencies (`@DeviceOnly`)
      and passes `detectGroup(Build.SOC_MODEL)`.
- [ ] **Step 4:** Use the `muninn-thor` emulator (it exists; if not, create it with
      `avdmanager create avd -n muninn-thor -k "system-images;android-33;google_apis;x86_64"`), set up with
      `hw.lcd.width=1920`, `hw.lcd.height=1080`, `hw.lcd.density=320`, `hw.dPad=yes`,
      `hw.keyboard=yes` and a second display (`hw.display1.width=1240`,
      `hw.display1.height=1080`, `hw.display1.density=320`) in its `config.ini`. Start it
      headless with `-no-window -no-audio -no-snapshot`, install the debug build and
      capture `adb exec-out screencap -p`. Drive focus with
      `adb shell input keyevent KEYCODE_DPAD_DOWN` and the `KEYCODE_BUTTON_*` codes.
      Compare against the comp, fix what one look shows, look again.
- [ ] **Step 5:** Run `scripts/check-android.sh all`. Expected: PASS.
- [ ] **Step 6: Commit** `feat(android): open on the consoles in the Splits Board theme`.

### Task 7: The player, game, device and data screens

**Files:**

- Create: `ui/components/Readout.kt`, `ui/components/PlayerTabs.kt`,
  `ui/components/ChoiceCard.kt`; `ui/screens/PlayerScreen.kt`, `GameScreen.kt`,
  `DeviceScreen.kt`, `DataScreen.kt`

**Interfaces:**

- Consumes: `playerView`, `gameView`, `AppState`, Task 6's components.

- [ ] **Step 1:** Continue the impeccable build with `AppResults.dc.html` (top screen) and
      `AppGame.dc.html`.
- [ ] **Step 2:** `PlayerScreen`: title row with the console name, "Adreno 740 · Thor Base,
      Pro, Max" and the sample tag; player tabs with their type tags (L1 and R1); the
      meta line; split rows with device count, "unverified", "maintainer-tested" and the
      glitch flag; unranked rows muted with their caption; the readout in the right third
      (title, gold number settling over 300 ms with ease-out, sentence, "Get it from
      [repository]", next best with its flag, "How these scores work" opening
      `https://muninn-thor.theprismsystem965.workers.dev/method/`). Focus starts on the
      first split and reports `FocusDriver`. A on a row opens its release page. The legend comes from `hints(state)`:
      "A Release page · X Console · L1 R1 Player · Y Pick a game", each only when live.
- [ ] **Step 3:** `GameScreen`: breadcrumb, headline, meta, the driver table (Driver, Avg
      fps, 1% low, Stutters/min, vs stock) with flagged rows showing the glitch flag and
      "n/a" cells, minor-glitch notes, unranked rows muted, and the game readout. Legend
      "A Release page · B Back to [player] · L1 R1 Game".
- [ ] **Step 4:** `DeviceScreen`: "Which Thor is this?" with one choice card per group
      (`groupLabel` over `gpuName` and the SoC), the current group focused.
      `DataScreen`: "updated ..." from the dataset, when results were last checked, the
      failure sentence if the last refresh failed ("Couldn't check for new results.",
      "This data needs a newer version of Muninn."), a primary "Check now", the license
      line "Results are published every night under CC BY 4.0." with a link to the data
      page, and in debug builds a Sample or Live segmented control.
- [ ] **Step 5:** Check every screen on the emulator at font scale 1.0 and 1.3
      (`adb shell settings put system font_scale 1.3`), with long names from the sample,
      and with the live (empty) dataset. Fix, look again.
- [ ] **Step 6:** Run `scripts/check-android.sh all`. Expected: PASS.
- [ ] **Step 7: Commit** `feat(android): show a player's splits and each game's drivers`.

### Task 8: The bottom screen

**Files:**

- Create: `ui/components/DeltaGraphView.kt`, `ui/screens/DriverPanelScreen.kt`,
  `ui/screens/BottomScreen.kt`, `BottomScreenPresentation.kt` (`@DeviceOnly`)
- Modify: `MainActivity.kt`, `ui/screens/MuninnApp.kt`

**Interfaces:**

- Consumes: `driverPanel`, `deltaGraph`, `AppState.focusedDriver`, `picking`,
  `bottomScreen`, `Screen.Games`.

- [ ] **Step 1:** Continue the impeccable build with the bottom screen of
      `AppResults.dc.html`.
- [ ] **Step 2:** `DeltaGraphView` draws `deltaGraph` on a Canvas: seam gridlines with
      mono labels, the muted stock line labeled "stock", the green line and 14% fill above
      stock (red below), 3.5 dp points, 5 dp gold points where the driver is best.
      `DriverPanelScreen` lays out heading, source line, "Release page", the caption "Lead
      over stock, game by game · gold where it's the best driver", the graph and the
      numbered games; it serves both the bottom screen and `Screen.Games`.
- [ ] **Step 3:** `BottomScreen` shows the focused driver's panel on player and game
      screens, with the picked row in the focus style while `picking` is set and a touch
      on a game opening it; the list scrolls to keep the pick in view. Elsewhere it shows "Results updated ..." with "Open a player
      to see its drivers here." `MainActivity` shows a `Presentation` on the first
      display in `DISPLAY_CATEGORY_PRESENTATION` (falling back to any non-default
      display), hosts a `ComposeView` with the activity as its lifecycle and saved-state
      owner, and reports `BottomScreen(attached)` from a `DisplayListener`. The
      presentation window sets `FLAG_NOT_FOCUSABLE`, so a touch there never takes key focus
      (and Back) from the top screen. It is shown in `onStart` and dismissed in `onStop`.
- [ ] **Step 4:** Check both displays on the emulator (`dumpsys SurfaceFlinger
--display-id` gives the ids; `screencap -d <id>`), then the single-display path by
      starting the emulator without the second display. If the emulator can't show a
      second display headless, say so and ask the maintainer to check the bottom screen on
      their Thor.
- [ ] **Step 5:** Run `scripts/check-android.sh all`. Expected: PASS.
- [ ] **Step 6: Commit** `feat(android): put the focused driver on the bottom screen`.

### Task 9: Finish and record

**Files:**

- Modify: `CLAUDE.md`, `DESIGN.md` and `.impeccable/design.json` (through the
  documenter), `.impeccable/surfaces/android.md` if the build settled an open question

- [ ] **Step 1:** Run the impeccable finish review on the three screens and the bottom
      screen against the comps; fix each material finding test-first where it touches
      logic, then take the verdict.
- [ ] **Step 2:** Record the shipped components in DESIGN.md through the impeccable
      documenter, keeping everything already there.
- [ ] **Step 3:** Confirm R8 kept the serializers. Locally and uncommitted, make the release
      build debuggable and signed with the debug key; install it, push the sample files
      into its cache with `adb shell run-as`, launch offline and open Eden Duo. Expected:
      the same readout as the debug build. Then revert the build change.
- [ ] **Step 4:** Update `CLAUDE.md`: the app reads the nightly data and caches it, debug
      builds read `site/fixtures/sample` in place, and the `muninn-thor` emulator recipe
      for layout checks (device checks still go to the maintainer's Thor).
- [ ] **Step 5:** Run `scripts/check-android.sh all` and `scripts/check-base.sh all`.
      Expected: PASS.
- [ ] **Step 6: Commit** `docs: record the app's results screens`.
