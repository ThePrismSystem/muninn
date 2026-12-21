# Muninn Compare Players Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let an owner pick one console game, see every player that runs it ordered by frame rate, and open a player's fastest run with the settings behind it, in the app and on the website.

**Architecture:** Scoring adds each player's top run for each game to `dataset.json`. The app and the site each build the same comparison from the dataset and the catalog, as they already do for their other views. The app gets a list of games per console and a compare screen, and the site gets the same two as static pages.

**Tech Stack:** Zod and TypeScript (`shared/`, `scoring/`), Astro with no client JavaScript (`site/`), Kotlin and Jetpack Compose (`android/`).

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md`. Beans: `muninn-hfzt`, `muninn-t7zk` and `muninn-4c5z`, under `muninn-kmka`.

## Global Constraints

- The screen compares players with players. In the owner's words, "choosing one of the entries would show the top fps's result with the settings that person used".
- `formatVersion` stays 1. Installed apps ignore unknown fields, and the new app must read a dataset that has no top runs.
- A top run never carries a device key, a device pseudonym or a session id.
- Text that a phone sent goes on a page only when it matches a list or pattern in `shared/`.
- No em or en dashes in copy. All prose and copy goes through the humanizer. All screens and pages go through the impeccable skill, inside the Splits Board look in `DESIGN.md`.
- Gold marks the best for the scope shown. Measured numbers are in Azeret Mono. A count keeps its noun with U+00A0.
- Every control in the app works with the D-pad and by touch, and the legend lists only live keys. The site has no client JavaScript.
- Coverage stays at 80% or more for each part. Commits are conventional and signed, and carry their bean updates.

## The comparison

Both views follow these rules for one GPU group, console and game.

1. **A player's driver** is the game's best driver as `gameBest` picks it, or stock when nothing beats stock. When nothing is ranked, or that driver has no average fps, it is the unflagged driver with the highest average fps, then the flagged one with the highest. When no driver has an average fps, the player has no driver, and its row says "No frame rate yet".
2. **A player is ranked** when its driver came from `gameBest` and has an average fps.
3. **Order:** ranked players first, then the rest. Within each, by average fps rounded to 0.1, then 1% low rounded to 0.1, highest first with missing values last, then catalog order.
4. **The leader** is the first ranked player, when at least two are ranked and it is ahead of the second on average fps or 1% low as rounded. Its fps takes gold. On an exact tie nobody leads.
5. **The top run** is the fastest single run by average fps among the player's counted sessions of that game. Runs marked "major" or "crashed" don't qualify. Any recorded run beats every typed one. Ties go to the higher 1% low, then the newer session, then the lower session id.

The list shows medians across devices for the best driver, and the top run is one person's run, so their numbers differ.

Copy, the same in the app and on the site:

| Where               | Text                                                                                                                                                    |
| ------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A game with players | "3 players · Peanuts Native leads at 41.0 fps"; "3 players · tied at 60.0 fps"; "3 players · only Eden Duo is ranked"; "2 players · not ranked yet"     |
| A game with one     | "Eden Duo · 31.4 fps"; "Eden Duo · not ranked yet"; "Eden Duo · no frame rate yet"                                                                      |
| Under the players   | "Muninn doesn't record resolution or in-game settings, and people aim for different frame rates. Part of a gap between two players can come from that." |
| Top run, recorded   | "Recorded 12 Dec 2026"                                                                                                                                  |
| Top run, typed      | "Typed in 12 Dec 2026 · unverified"                                                                                                                     |
| Top run, minor      | "Minor glitches"                                                                                                                                        |
| No top run          | "No top run yet. A run counts once it finishes without major glitches."                                                                                 |

## Review Focus

1. A dataset cached before this change, and the live one until the next nightly run, has no `topRun`. The app reads it and shows the "No top run yet" text.
2. Every run of a game on one player crashed. The player still shows, last and without a number, with no top run.
3. Two players sit at the same frame rate cap. The 1% low decides, and an exact tie has no gold.
4. A typed run claims a higher fps than any recorded one. The recorded run is the top run.
5. A phone sends a made-up fan setting, profile name or player version. The page leaves that line out.

---

### Task 1: The top run in the dataset

**Files:**

- Create: `shared/src/runs/settings.ts`, `shared/src/runs/settings.test.ts`
- Create: `scoring/src/top-run.ts`, `scoring/src/top-run.test.ts`
- Modify: `shared/src/dataset/schema.ts`, `shared/src/dataset/schema.test.ts`, `shared/src/index.ts`
- Modify: `shared/src/catalog/validate.ts` and its test: a player can't have the id `games`, which is a page address on the site
- Modify: `scoring/src/results.ts`, `scoring/src/results.test.ts`
- Modify: `site/fixtures/sample/dataset.json`, `site/fixtures/sample/catalog.json`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/data/Dataset.kt`, `DataFormatTest.kt`

**Interfaces:**

- Produces, in `@muninn/shared`:

```ts
export const PERFORMANCE_MODES = ["Standard", "Performance", "High performance"] as const;
export const FAN_SETTINGS = ["Quiet", "Smart", "Sport", "Custom"] as const;
/** ClusterTune's built-in profiles, and "Custom" for one the owner made. */
export const TUNER_PROFILES = [
  "Stock",
  "Small Underclock",
  "Medium Underclock",
  "Large Underclock",
  "Custom",
] as const;
export const publishedVersion = z
  .string()
  .max(32)
  .regex(/^v?\d+(?:[.\-+_][0-9A-Za-z]+)*$/);

export const topRunSchema = z.strictObject({
  driver: text,
  averageFps: z.number().positive(),
  onePercentLowFps: fps,
  stuttersPerMinute: fps,
  glitches: z.enum(["none", "minor"]),
  entry: z.enum(["recorded", "typed"]),
  submittedAt: z.iso.datetime(),
  thorModel: slug,
  targetFps: z.number().positive(),
  playerVersion: publishedVersion.nullable(),
  performanceMode: z.enum(PERFORMANCE_MODES).nullable(),
  fanSetting: z.enum(FAN_SETTINGS).nullable(),
  /** Only with the Custom fan setting. */
  fanSpeedPercent: z.int().min(0).max(100).nullable(),
  /** ClusterTune's caps. Caps read from Android move with heat, so they aren't published here. */
  tuning: z
    .strictObject({
      profile: z.enum(TUNER_PROFILES).nullable(),
      cpuMaxKhz: z.array(z.int().positive().nullable()).min(1),
      gpuMaxHz: z.int().positive().nullable(),
    })
    .nullable(),
});
export type TopRun = z.infer<typeof topRunSchema>;
```

and `topRun: topRunSchema.nullable()` beside `drivers` in each of a player result's `games`.

- Produces, in `scoring/src/top-run.ts`: `topRun(sessions: readonly { session: Session; runs: readonly ScoredRun[] }[]): TopRun | null`.
- Produces, in the app: `TopRun` and `Tuning` data classes with the same fields and `GameResult.topRun: TopRun? = null`. `glitches`, `entry`, `performanceMode`, `fanSetting` and `profile` are strings, so a value added later doesn't make the app drop the player.

- [ ] **Step 1: Write the failing tests**

`settings.test.ts`: `publishedVersion` takes "1.4.1", "v0.0.4-rc3", "2122.1", "2512-123" and refuses "best emulator ever", "1.0 visit example.com" and 33 characters.

`schema.test.ts`: a game with a full `topRun` parses, and so does `topRun: null`. One with `glitches: "major"`, a `device` field or a fan setting outside the list is refused.

`validate.test.ts`: a player with the id `games` is refused.

`top-run.test.ts`, with sessions from `scoring/src/testing/fixtures.ts`:

- `picks the fastest run and carries its session's settings`
- `leaves out runs marked major or crashed, and runs without a frame rate`
- `prefers a recorded run to a faster typed one`
- `takes the fastest typed run when nothing was recorded`
- `breaks a tie by 1% low, then the newer session, then the lower id`
- `is null when every run crashed`
- `drops a performance mode, fan setting, profile or version it doesn't know`
- `drops a fan speed without the Custom fan setting`
- `has no tuning when the caps came from Android`

`results.test.ts`: `publishes each player's top run for each game`, and `leaves held sessions and hidden devices out of the top run`.

- [ ] **Step 2: Run them to see them fail**

Run: `pnpm --filter @muninn/shared test` and `pnpm --filter @muninn/scoring test`
Expected: FAIL on the missing exports and the missing `topRun`.

- [ ] **Step 3: Implement `settings.ts`, the schema, `topRun` and its call in `buildResults`**

- [ ] **Step 4: Extend the sample**

Every game in `site/fixtures/sample/dataset.json` gets a `topRun` a little above its best driver's average fps. In Tears of the Kingdom on `adreno-740`, Peanuts Native joins, ranked and ahead of Eden Duo, and so does Asterwake, with one device and no rank. Super Mario Odyssey ends in an exact tie between Eden Duo and Peanuts Native. Among the top runs, one is typed, one has minor glitches, one has no tuning, one has the Medium Underclock profile, one has a custom fan speed, and one game has `null`. Asterwake is added to the sample catalog with the entry it has in `catalog/players.json`.

- [ ] **Step 5: Mirror it in the app, test first**

`DataFormatTest.kt`: `readsEachPlayersTopRun` from the sample; `readsAGameWithoutATopRun`, whose `topRun` is null; `keepsAPlayerWhoseTopRunHasAnUnknownFan`.

- [ ] **Step 6: Run every check that reads the dataset**

Run: `scripts/check-shared.sh all`, `scripts/check-scoring.sh all`, `scripts/check-site.sh all` and `scripts/check-android.sh all`
Expected: all exit 0. A test that counts the sample's players or games changes only where the sample did.

- [ ] **Step 7: Commit**

`feat(scoring): publish each player's fastest run for each game`

### Task 2: The app's comparison and its navigation

**Files:**

- Create: `results/CompareView.kt`, `results/TopRunView.kt`, `app/Compare.kt` under `android/app/src/main/kotlin/io/github/theprismsystem/muninn/`
- Test: `results/CompareViewTest.kt`, `results/TopRunViewTest.kt`, `app/CompareNavigationTest.kt`, `app/KeysTest.kt`, `app/ScreensTest.kt`
- Modify: `app/Screen.kt`, `app/AppState.kt`, `app/Navigation.kt`, `app/Keys.kt`, `app/Hint.kt`, `app/ScreenViews.kt`

**Interfaces:**

- Consumes: `TopRun` and `GameResult.topRun`; `gameBest`, `playersOf`, `formatNumber`, `formatTime` and `plural`.
- Produces:

```kotlin
data class GameChoice(val game: String, val title: String, val line: String)
/** Games two or more players have, then games only one has, each in title order. */
data class GameChoices(val shared: List<GameChoice>, val single: List<GameChoice>)
fun gameChoices(data: ResultsData, group: GpuGroup, console: String): GameChoices

data class Fact(val label: String, val value: String, val mono: Boolean)
data class TopRunView(
    val driver: String, val source: Source?, val averageFps: String, val onePercentLowFps: String,
    val stuttersPerMinute: String, val minorGlitches: Boolean, val facts: List<Fact>, val origin: String,
)
fun topRunView(data: ResultsData, run: TopRun, zone: ZoneId): TopRunView

data class ComparedPlayer(
    val player: String, val name: String, val kind: PlayerKind?, val driver: String?, val caption: String,
    val averageFps: String?, val onePercentLowFps: String, val stuttersPerMinute: String,
    val ranked: Boolean, val leads: Boolean, val flagged: Boolean, val topRun: TopRunView?,
)
data class CompareView(
    val console: String, val game: String, val title: String, val breadcrumb: String, val meta: String,
    val players: List<ComparedPlayer>,
)
/** Null when no player has the game. */
fun compareView(data: ResultsData, group: GpuGroup, console: String, game: String, zone: ZoneId): CompareView?
```

- Produces `Screen.ConsoleGames(console: String, game: String?)` and `Screen.Compare(console: String, game: String, player: String?)`. A null or missing player shows the first one.
- Produces `Action.CompareGame(game: String)`, `Action.CompareFrom(player: String, game: String)`, `Action.SelectPlayer(player: String)` and `Action.OpenCompared(player: String)`. `LiveKeys.x: Action?` replaces `LiveKeys.console: Boolean`.
- Produces `bottomPrompt(state: AppState): Int`, the string resource the bottom screen shows when it has no driver panel.

- [ ] **Step 1: Write the failing view tests**

One test for each numbered rule and each line of the copy table, with its exact text. Then:

- `gameChoices` puts shared games before single ones, each in title order.
- `compareView` is null for a game nobody has.
- A ranked player's caption is "Mr. Purple Turnip T22 · 4 devices". An unranked one's is "Mr. Purple Turnip T22 · needs 2 more devices", or "not ranked yet" with enough devices. A player with no driver has "No frame rate yet".
- Facts come in this order: Thor, Performance mode, Fan, Clocks, Player version, Target. A null leaves its line out. The fan reads "Custom · 55%". Clocks read "Medium Underclock · CPU 1.79, 2.80, 2.59 GHz · GPU 550 MHz", with "unread" for a null cap, and start at "CPU" when the profile is null.

- [ ] **Step 2: Write the failing navigation tests**

- X on the consoles opens `ConsoleGames` for the console in focus, or the first when none is.
- `CompareGame` stores the game in `ConsoleGames` and opens `Compare`, so Back returns to that game's row.
- X on a player's game opens `Compare` on that player when two or more players have the game. With one, X does nothing and the legend leaves it out.
- Opening `Compare` when one is already on the stack returns to it with the new game and player, so the stack doesn't grow.
- `SelectPlayer` changes the top `Compare`'s player and nothing else.
- `OpenCompared` goes back when that player's game is right under `Compare`, and otherwise opens it. Back from there returns to the same player.
- New data keeps `ConsoleGames` and `Compare` while they have results. A selected player that is gone gives way to the first one. A game that is gone returns to the consoles.
- L1, R1 and Y do nothing on either screen.
- The legend: "X Compare by game" on the consoles, "X Compare players" on a game, "A Open" and "B Back" on `ConsoleGames`, "A Open Peanuts Native" and "B Back" on `Compare`.
- The bottom screen's prompt: "Pick a game to compare its players." on `ConsoleGames`, "Open a player to see every driver tested in it." on `Compare`, and the current text elsewhere.

- [ ] **Step 3: Run both to see them fail, then implement**

Run, in `android/`: `./gradlew :app:testDebugUnitTest`
Expected: FAIL on the missing names first, PASS after.

- [ ] **Step 4: Run `scripts/check-android.sh all`, expect exit 0, and commit**

`feat(android): compare players on one game`

### Task 3: The app's screens

**Files:**

- Create: `ui/screens/ConsoleGamesScreen.kt`, `ui/screens/CompareScreen.kt`
- Modify: `ui/screens/MuninnApp.kt`, `ui/screens/ConsolesScreen.kt`, `ui/screens/GameScreen.kt`, `ui/screens/BottomScreen.kt`, `res/values/strings.xml`
- Modify: `DESIGN.md`: both screens in the Layout list, and the gold rule's scope as "the player, one game, or one game across players"

**Interfaces:**

- Consumes: Task 2's views, screens and actions; `SplitRowFrame`, `TypeTag`, `GlitchFlag`, `SampleTag`, `TonalButton`, `TextLink`, `FadingColumn`, `ReadoutNumber`.

- [ ] **Step 1: Read impeccable's `operate.md` and `craft-floor.md`, then build the screens**

`ConsoleGamesScreen`: a breadcrumb row ("Switch · Adreno 740"), the headline "Compare players by game", then a lazy list of split rows, each a game title over its line. Shared games come first, and single ones follow under the muted label "Only one player so far". The row for `ConsoleGames.game` takes focus, or the first.

`CompareScreen` has the game screen's layout: breadcrumb, game title, the meta line "Average fps with each player's best driver", then two columns. The left is a table of split rows: the player's name with its type tag over its caption, then 1% low, stutters a minute, and average fps largest at the right, gold for the leader. Unranked players follow in muted text, and the note from the copy table ends the list. The right, 236 dp wide, is the selected player's top run: "Peanuts Native's top run", its fps at readout size in chalk, its driver, "Get it from" its repository, 1% low, stutters, minor glitches if any, the facts as label over value, its origin, and the link "How players are compared". The right column scrolls, and its two links take focus, so the D-pad can reach all of it.

Focus selects a row and the right column follows. A opens the selected player's game. A tap on another row moves focus to it, and a tap on the selected row opens it.

`ConsolesScreen` ends each console's players with a "Compare players by game" row, before the note on missing players. `GameScreen` gets a "Compare players" tonal button in its breadcrumb row when X is live.

- [ ] **Step 2: Check it on the `muninn-thor` emulator with the sample**

Look at a screenshot of each: the games list; Tears of the Kingdom with each of its three players selected; the tie in Super Mario Odyssey; a typed top run; no top run; the bottom screen on both; font scale 1.3; one display. Walk the whole path once with the D-pad alone and once by touch alone.

- [ ] **Step 3: Run `scripts/check-android.sh all`, expect exit 0, and commit**

`feat(android): add the game list and compare screens`

### Task 4: The site's pages

**Files:**

- Create: `site/src/lib/compare.ts`, `site/src/lib/compare.test.ts`
- Create: `site/src/pages/[group]/[console]/games/index.astro`, `site/src/pages/[group]/[console]/games/[game]/index.astro`
- Create: `site/src/components/CompareRow.astro`, `site/src/components/TopRun.astro`
- Modify: `site/src/lib/view.ts`, `site/src/lib/names.ts`, `site/src/lib/format.ts` and their tests
- Modify: `site/src/components/Home.astro`, `site/src/pages/[group]/[console]/[player]/[game]/index.astro`, `site/test/build.test.ts`
- Modify: `DESIGN.md` (Website components)

**Interfaces:**

- Consumes: `TopRun` from `@muninn/shared`.
- Produces, in `compare.ts`: `gameChoices(data, group, consoleId)` and `compareView(data, group, consoleId, game)`, with the app's rules, field names and text. `compareView` adds `href` to each player and `preview`, `groupLinks` and `updated` to the page.
- Produces `paths.games(group, console)` as `/<group>/<console>/games/` and `paths.compare(group, console, game)` as `/<group>/<console>/games/<game>/`. `LinkTarget` gains `{ kind: "games"; console }` and `{ kind: "compare"; console; game }`.

- [ ] **Step 1: Write the failing view tests**

The app's cases, with the same expected order and text. `groupLinks` points at the same page in the other GPU group when it has one, else at that group's home. The preview title is "Tears of the Kingdom (Switch) on Adreno 740: Peanuts Native leads at 41.0 fps"; without a leader it ends in the text after "·" in the game's line.

- [ ] **Step 2: Run them to see them fail, then implement the views**

Run: `pnpm --filter @muninn/site test`
Expected: FAIL first, PASS after.

- [ ] **Step 3: Build the pages through the impeccable skill**

The compare page has crumbs, the game title, the meta line, and a list of `CompareRow`s: the player's name linked to its page for this game, its caption, 1% low, stutters, and its fps at the right. Each row holds a `<details>` with the summary "Top run", and the first row's is open. The note from the copy table closes the list. The games page lists shared games, then single ones, as in the app. Home links each console to its games page, and a player's game page links to the comparison when two or more players have the game.

- [ ] **Step 4: Extend the build test, look at the pages and commit**

The build test expects both kinds of page from the sample and none from the empty dataset. Look at screenshots at phone and desktop widths, in the light and dark themes.

Run: `scripts/check-site.sh all`
Expected: exit 0.

`feat(site): compare players on one game`

### Task 5: Docs

**Files:**

- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md`, `CLAUDE.md`, `site/src/pages/method.astro`

- [ ] **Step 1: Describe the top run and the comparison, through the full humanizer process**

The spec's dataset and results sections; the app and site paragraphs in `CLAUDE.md`; and on the method page, how players are ordered, what a top run is, and that Muninn doesn't record resolution or in-game settings.

- [ ] **Step 2: Run `scripts/check-base.sh all` and `scripts/check-site.sh all`, expect exit 0, and commit**

`docs: explain the player comparison and top runs`
