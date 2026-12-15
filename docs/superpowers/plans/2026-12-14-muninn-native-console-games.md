# Native Players Pick Console Games Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A native player (kind `native-port`) picks its game from its console's games list, the way an emulator does, instead of being a game of its own.

**Architecture:** Native players such as Peanuts Native, Asterwake, Banana Native and Pocket Native turn a dump of a game the owner has into something that runs natively, and each runs many games. The catalog stops adding a game per native player, the published catalog drops the `nativePort` flag on games, scoring checks a native player's game against its console's list, and the app's setup offers the console's games to every player. The player kind and its "Native port" tag stay.

**Tech Stack:** TypeScript and Zod (`shared/`, `scoring/`, `site/`), Vitest; Kotlin, kotlinx.serialization and JUnit (`android/`).

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (Terms, Architecture > Games, Left to the builder). The user changed the rule on 2026-12-14: native players are game runtimes, so "A native port is its own game entry" no longer holds. Task 3 rewrites those lines.

## Global Constraints

- Each part keeps its own check script green: `scripts/check-android.sh all`, `scripts/check-shared.sh all`, `scripts/check-scoring.sh all`, `scripts/check-site.sh all`, and `scripts/check-base.sh all` for docs.
- Coverage floor 80% per part; Codecov's patch target is 90%.
- Kotlin: detekt defaults (TooManyFunctions 11, ReturnCount 2, MaxLineLength 120) and ktlint import order.
- Conventional Commits, signed, body lines at most 100 characters; no AI tools named anywhere.
- Prose in docs goes through the humanizer skill.
- No app release exists yet, so dropping `nativePort` from the published catalog breaks no installed release. The app reads JSON with `ignoreUnknownKeys = true`.
- The player kind stays `"emulator" | "native-port"`, and the app and site keep showing the "Native port" tag.

## Review Focus

- A setup saved before the update, with Peanuts Native and the game `peanuts-native`, reopens asking "Choose the game." rather than crashing or keeping a game that no longer exists. Pinned in Task 2 (`SetupTest`).
- A session from an older app build that names the native player itself as the game is refused with "isn't one of this console's games". Pinned in Task 2 (`rules.test.ts`, path and message).
- A catalog cached by an older build still carries `nativePort` on games; the new app reads it without failing. Pinned in Task 2 (`DataFormatTest`, which injects the key itself).
- A games file may hold an id that is also a native player's id; that is no longer a collision. Pinned in Task 2 (`validate.test.ts`).
- Moving from an emulator to a native player on the same console keeps the game already picked. Pinned in Task 1 (`SetupTest`).

---

### Task 1: The app offers console games to native players

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/GameSearch.kt`
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/Edits.kt` (`withPlayer`)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/ui/screens/SetupPickers.kt:124` (the `searchGames` call)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/session/GameSearchTest.kt`, `.../session/SetupTest.kt`

**Interfaces:**

- Produces: `searchGames(catalog: Catalog, console: String, query: String, limit: Int = 50): List<CatalogGame>`, with no player parameter; `Setup.withPlayer(choice)` keeps its signature. `CatalogGame` keeps `nativePort` until Task 2, because the fixtures still carry it and `DataFormatTest` parses them strictly.

- [ ] **Step 1: Write the failing tests**

`GameSearchTest`: change the `ids` helper to `searchGames(catalog, "switch", query, limit)` and drop its `player` argument. Delete `givesANativePortOnlyItsOwnGame` and `neverGivesAnEmulatorANativePort`, and drop the now unused `eden` property if nothing else reads it.

`SetupTest`: replace `givesANativePortItsOwnGame` with:

```kotlin
@Test
fun keepsTheGameWhenANativePortTakesOverOnTheSameConsole() {
    val port = catalog.player("peanuts-native").copy(customDrivers = CustomDrivers(listOf("x"), "1"))
    val switch = catalog.consoles.first { it.id == "switch" }
    val eden = playerChoices(catalog).first { it.player.id == "eden-duo" }
    val picked = Setup().withPlayer(eden).copy(game = "super-mario-odyssey")
    assertEquals("super-mario-odyssey", picked.withPlayer(PlayerChoice(switch, port)).game)
    assertEquals(null, Setup().withPlayer(PlayerChoice(switch, port)).game)
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run in `android/`: `./gradlew :app:testDebugUnitTest --tests '*GameSearchTest' --tests '*SetupTest'`
Expected: FAIL. `GameSearchTest` doesn't compile against the four-argument `searchGames`, and once it does, `keepsTheGame...` gets `peanuts-native` from `withPlayer`.

- [ ] **Step 3: Implement**

In `searchGames`, drop the `player` parameter, the native-port early return and the `!it.nativePort` filter, and say in the KDoc that it searches a console's games for any player. Update the call in `SetupPickers.kt`. In `withPlayer`, set `game = game.takeIf { sameConsole }` for every kind, and rewrite the KDoc ("keeps the game picked so far only on the same console"). Remove imports that become unused.

- [ ] **Step 4: Run the tests to verify they pass, then the whole part**

Run in `android/`: the Step 2 command, then `cd .. && scripts/check-android.sh all`
Expected: PASS, lint clean (detekt's `UnusedParameter` included), coverage verify passes.

- [ ] **Step 5: Commit**

```bash
git add android/app/src
git commit -m "feat(android): offer native players their console's games"
```

### Task 2: The catalog lists no player as a game

**Files:**

- Modify: `shared/src/catalog/validate.ts` (`nativePortIds`, `gamesIssues`, `catalogGames`)
- Modify: `shared/src/catalog/schema.ts` (`CatalogGame`, `publishedCatalogSchema.games`)
- Modify: `scoring/src/rules.ts` (`RulePlayer.kind`, `RuleCatalog.games` comment, the game checks at lines 93-100)
- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/data/Catalog.kt` (`CatalogGame` at line 76-83)
- Modify: `site/fixtures/sample/catalog.json`, `site/fixtures/sample/dataset.json`, `site/fixtures/empty/catalog.json`
- Test: `shared/src/catalog/validate.test.ts`, `shared/src/catalog/load.test.ts`, `scoring/src/rules.test.ts`, `site/src/lib/view.test.ts`, `android/app/src/test/kotlin/io/github/theprismsystem/muninn/results/ViewsTest.kt`, `.../session/SetupTest.kt`, `.../data/DataFormatTest.kt`

**Interfaces:**

- Consumes: Task 1's `searchGames(catalog, console, query, limit)`.
- Produces: `CatalogGame` in `shared` is `{ id, title, console }`; `publishedCatalogSchema.games` items are `z.strictObject({ id: slug, title: text, console: slug })`; `validateCatalog(raw).games` holds only games-file entries, each console's in file order. In the app, `data class CatalogGame(val id: String, val title: String, val console: String)`.

- [ ] **Step 1: Write the failing tests**

`validate.test.ts`: replace "lists each console's games and makes each native port a game" with "lists each console's games and no player", expecting exactly `[{ id: "alpha-quest", title: "Alpha Quest", console: "switch" }]` for the same input. Replace "rejects a game that collides with a native port" with "accepts a game that shares a native port's id", expecting `validateCatalog(...)` with the `{ id: "peanuts-native", title: "Peanuts" }` game to succeed and its games to equal `[{ id: "peanuts-native", title: "Peanuts", console: "switch" }]`.

`load.test.ts`: in "loads the committed catalog", replace the `toContainEqual` on the Peanuts Native game with `expect(catalog.games.some((game) => game.id === "peanuts-native")).toBe(false)`. In "loads a catalog without a games folder", expect `loadCatalog(dir).games` to equal `[]`.

`rules.test.ts`: replace "on a native port names the port as its game" with "runs a console game on a native port", expecting `paths(typedSubmission({ player: "peanuts-native", game: "alpha-quest" }))` to equal `[]`. Add "refuses a native port named as its own game", expecting `sessionIssues(typedSubmission({ player: "peanuts-native", game: "peanuts-native" }), testRules)` to contain `{ path: "game", message: "isn't one of this console's games" }`. In the catalog table, drop the rows "an emulator running a native port" and "a native port running another game".

`view.test.ts` (line 432) and `ViewsTest.kt` (`saysStockIsFineInAGameNoDriverBeatsByTheMargin`): call `gameView` for Peanuts Native with `"super-mario-odyssey"` in place of `"peanuts-native"`; the expected readout stays.

`SetupTest.kt`: add

```kotlin
@Test
fun asksForAGameWhenASavedSetupNamesTheNativePortAsItsGame() {
    val saved = Setup(console = "switch", player = "peanuts-native", game = "peanuts-native")
    assertTrue(SetupIssue.PickGame in issues(saved))
}
```

(`issues` is `SetupTest`'s helper over `setupIssues(setup, catalog, model, installed)`. `SetupIssue.PickGame` is the issue the app words as "Choose the game.")

`DataFormatTest.kt`: in `parsesTheSampleCatalogStrictly`, expect 36 games. Add:

```kotlin
@Test
fun readsACatalogGameThatStillCarriesNativePort() {
    val title = "\"title\": \"Tears of the Kingdom\""
    val older = fixture("sample/catalog.json").replaceFirst(title, "$title, \"nativePort\": false")
    val games = DataFormat.parseCatalog(older).games
    assertEquals(CatalogGame("tears-of-the-kingdom", "Tears of the Kingdom", "switch"), games.first())
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `pnpm --filter @muninn/shared test`, `pnpm --filter @muninn/scoring test`, `pnpm --filter @muninn/site test`, and in `android/` `./gradlew :app:testDebugUnitTest --tests '*ViewsTest' --tests '*SetupTest' --tests '*DataFormatTest'`
Expected: FAIL. Shared still adds Peanuts Native as a game and reports the collision; scoring still demands the port as its game; the views find no `super-mario-odyssey` results for Peanuts Native; the saved setup still finds `peanuts-native` among the sample's switch games; `DataFormatTest` doesn't compile against the four-field `CatalogGame`.

- [ ] **Step 3: Implement**

`validate.ts`: delete `nativePortIds`; `gamesIssues` starts each console's `seen` set empty; `catalogGames` maps only `catalog.games[entry.id]?.games` to `{ ...game, console: entry.id }`, and its comment says "Each console's listed games, in catalog order." `schema.ts`: drop `nativePort` from `CatalogGame` and from `publishedCatalogSchema.games`, and change the `CatalogGame` comment to "A game on one console." `rules.ts`: delete `gameIsPort`, the two native-port branches and `RulePlayer.kind` (and where `ruleCatalog` fills it), so the game check is only "isn't one of this console's games"; the `games` comment becomes "Each console's game ids." `Catalog.kt`: drop `nativePort` from `CatalogGame` and change its KDoc to "A game on one console."

Fixtures: in `site/fixtures/sample/catalog.json` and `site/fixtures/empty/catalog.json`, delete the `peanuts-native` game and the `nativePort` key from every game. In `site/fixtures/sample/dataset.json`, change Peanuts Native's game id from `peanuts-native` to `super-mario-odyssey`, keeping its numbers.

Then run `grep -rn "nativePort" shared scoring site android/app/src api catalog --include=*.ts --include=*.kt --include=*.astro --include=*.json` and `grep -rn '"peanuts-native"' site/fixtures`. Expected: no `nativePort` matches outside the injected string in `DataFormatTest`, and `peanuts-native` only as a player id.

- [ ] **Step 4: Run the tests to verify they pass, then every part**

Run: `scripts/check-shared.sh all`, `scripts/check-scoring.sh all`, `scripts/check-site.sh all`, `scripts/check-android.sh all`
Expected: all PASS.

- [ ] **Step 5: Commit**

```bash
git add shared scoring site android/app/src
git commit -m "feat(shared): list native players' games from their console"
```

### Task 3: The docs say native players run their console's games

**Files:**

- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` (Terms at line 16-19, Architecture > Games at line 333-336, Left to the builder at line 366)
- Modify: `catalog/README.md` (line 39-40, "A native port needs no entry...")
- Modify: `api/README.md` (line 77, the native-port rule)
- Check: `CLAUDE.md` for any sentence that treats a native port as its own game

- [ ] **Step 1: Rewrite the lines**

Spec Terms: a native port turns a dump of a game the owner has into something that runs natively instead of emulating the console; Peanuts Native, Asterwake, Banana Native and Pocket Native are examples, and each runs many of its console's games. Spec Games: drop "A native port is its own game entry." and say every player, native ports included, picks from its console's games. Left to the builder: drop "and each native port". `catalog/README.md`: a native port picks from its console's games like an emulator. `api/README.md`: remove the native-port rule from the list. Run each new paragraph through the humanizer skill.

- [ ] **Step 2: Check**

Run: `scripts/check-base.sh all`
Expected: PASS (markdownlint, prettier).

- [ ] **Step 3: Commit**

```bash
git add docs/superpowers/specs/2026-12-10-muninn-design.md catalog/README.md api/README.md CLAUDE.md
git commit -m "docs: native players run their console's games"
```
