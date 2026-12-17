# Your Games and a Movable Run Bar Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Record's game picker lists the games the owner has run in Peanuts Native, Asterwake, Banana Native and Cemu first, and the run bar starts at the top left, can be dragged anywhere, remembers its place per player, and never squeezes its button.

**Architecture:** The Shizuku shell service may list those four players' shared `files` folders and read two kinds of file there: the readiness reports Peanuts Native, Asterwake and Banana Native write per game (`readiness-<title id>.txt`, with a `Game: <title> <title id>` line) and Cemu's `title_list_cache.xml`. Plain Kotlin parses them and matches each title to the catalog by a normalized title within the console its title ID names. The session view model reads them when the setup's player changes, and the game picker shows the matches as "Your games" above the search. The run bar's window moves to gravity top-start with a remembered offset, a drag moves it, and its label is measured after its button.

**Tech Stack:** Kotlin, Jetpack Compose, Shizuku user service, kotlinx.serialization, JUnit, kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (The recording session, step 1). DESIGN.md for the picker and the run bar.

## Global Constraints

- Never commit or host game files, ROMs, BIOS files or keys. Test fixtures are written by hand: made-up content paths, no SD card IDs, no ROM file names.
- Muninn reads the players' files only through the shell service's allow-list, which names each path exactly. It never reads Eden Duo's folders.
- What Muninn reads about the owner's games is never sent with a session (Debug info's Share can still export it).
- The shell is read only while Muninn is in front (setup), never during a run.
- Run all prose through the humanizer skill; design through the impeccable skill.
- Detekt limits: TooManyFunctions fires at 11 (SessionViewModel, RunService and ThorCopy.kt are at 10: new logic goes in new, tested classes or files; `@DeviceOnly` classes hold wiring only), ReturnCount 2, MaxLineLength 120, CyclomaticComplexMethod 15. `./gradlew :app:ktlintFormat` fixes formatting.
- Checks: `scripts/check-android.sh lint` and `test` after each task; `all` before the PR. Patch coverage must stay at or above 90%.

## Review Focus

1. A player whose folder doesn't exist, can't be listed (Shizuku stopped, not allowed) or holds no readable file: the picker shows search alone, with no error and no empty "Your games" heading.
2. A readiness file whose `Game:` line is missing, malformed or has a title ID that isn't 16 hex digits: that file is skipped, the rest still count.
3. A title that matches no catalog game, a title ID whose console the player doesn't run (`0400…` in Peanuts Native), or one for the other console of a two-console player (Asterwake with Switch chosen): it is left out of "Your games", and Debug info shows it unmatched.
4. The owner picks another player before the first read answers: the late answer never fills the picker for the wrong player.
5. The bar dragged to the right edge, then its content grows (Armed → Recording with a long driver name): the bar stays on screen; a saved position from a larger screen is clamped on screen.

---

### Task 1: Parse the players' game files and match them to the catalog

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/session/PlayedGames.kt`
- Create: `android/app/src/test/resources/played/readiness-switch.txt`, `readiness-switch-2.txt`, `title_list_cache.xml` (hand-written; see constraints)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/session/PlayedGamesTest.kt`
- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` (step 1)

**Interfaces:**

- Produces: `data class PlayedTitle(val title: String, val titleId: String)`; `fun readinessTitle(report: String): PlayedTitle?`; `fun cemuTitles(xml: String): List<PlayedTitle>`; `fun titleConsole(titleId: String, player: PlayerEntry): String?`; `fun normalizedTitle(title: String): String`; `fun yourGames(titles: List<PlayedTitle>, player: PlayerEntry, console: String, catalog: Catalog): List<String>` (the chosen console's catalog game ids, in the order read, without repeats).

- [ ] **Step 1: Write the failing tests**

`readsTheGameLine`: the Peanuts fixture (a trimmed report with `Game: Mario Kart 8 Deluxe 0100152000022000 (start-up check)`) gives `PlayedTitle("Mario Kart 8 Deluxe", "0100152000022000")`; a title with a colon (`Pokémon Legends: Z-A 0100F43008C44000`) keeps it.
`skipsAReportWithoutAGame`: no `Game:` line, a `Game:` line without an ID, and an ID of 15 hex digits all give null.
`readsCemusTitles`: the fixture with two titles gives both, and `&amp;` in a name reads as `&`.
`namesTheConsoleFromTheTitleId`: `0100…` is `switch` and `0400…` is `switch-2` for Asterwake (both consoles); `0400…` for Peanuts Native and `0100…` for Banana Native are null; Cemu's `0005…` titles are `wii-u`.
`matchesTitlesByNormalizedName`: "SONIC X SHADOW GENERATIONS" finds "Sonic x Shadow Generations", "Pokemon Pokopia" finds "Pokémon Pokopia", "THE LEGEND OF ZELDA The Wind Waker HD" finds "The Legend of Zelda: The Wind Waker HD"; an unknown title, a duplicate and a title for the other console (Asterwake's `0400…` game with `switch` chosen) are left out; order follows the titles; "Game™ Name" matches "Game Name".

- [ ] **Step 2: Run them to see them fail**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests '*PlayedGamesTest'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement**

`normalizedTitle`: drop ™ ® ©, NFKD, drop combining marks, lowercase, keep `[a-z0-9]`. `titleConsole`: the prefix names the console (`0100` → `switch`, `0400` → `switch-2`, `0005` → `wii-u`), and it counts only when the player runs that console. A readiness `Game:` line is `Game: <title> <16 hex> …`; Cemu's entries are `<title titleId="…">…<name>…</name>`, read with a regex and the five XML entities unescaped. When several catalog games share a normalized title, the first in catalog order wins.

- [ ] **Step 4: Run the tests to see them pass**, then `scripts/check-android.sh lint`.

- [ ] **Step 5: Spec.** Step 1 of the recording session gains: where the player leaves a list Muninn can read, the game choice starts with the games the owner has run in it, and the list is never sent with a session. The frame-capture section that says the service runs only `dumpsys` names its other commands. Humanize, then commit `feat(android): read which games the owner has run in a player`.

### Task 2: Let the shell service list and read the players' game files

**Files:**

- Modify: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/capture/ShellCommand.kt`, `capture/ShellService.kt` (refused text)
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/capture/ShellCommandTest.kt`

**Interfaces:**

- Produces: `internal val GAME_LIST_PACKAGES: Map<String, GameFiles>` with `enum class GameFiles { READINESS, CEMU }` for `dev.nxnative.android.peanuts`, `dev.asterwake.android`, `dev.bananative.android` (READINESS) and `info.cemu.cemu` (CEMU); `internal fun playerFilesFolder(pkg: String): String` = `/sdcard/Android/data/<pkg>/files`; `internal fun listFolderCommand(path: String): List<String>` = `ls -t <path>` (newest first, so the games run last come first); `CEMU_TITLES = "title_list_cache.xml"`.

- [ ] **Step 1: Failing tests** `allowsThePlayersGameFiles`: `ls` of each package's `files` folder; `cat` of `…/peanuts/files/readiness-0100152000022000.txt` and of Cemu's `title_list_cache.xml` are allowed. `refusesOtherGameFiles`: `ls` of Eden Duo's folder, of `/sdcard/Android/data`, `cat` of `readiness-../x.txt`, of a readiness file in Cemu's folder, of `title_list_cache.xml` in Peanuts' folder, and a readiness name with 15 hex digits are refused.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** in a helper `allowedGameFile(args)` (keeps `allowedCommand` under the complexity limit): the folder is compared by string equality with `playerFilesFolder(pkg)` for a package in the map, and a regex checks only the file name (`readiness-[0-9A-Fa-f]{16}\.txt` in a READINESS folder; `title_list_cache.xml` in Cemu's).
- [ ] **Step 4: Run, expect PASS**; lint. Commit `feat(android): let the shell service read players' game lists`.

### Task 3: Read a player's games through the shell

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/device/GameLibrary.kt`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/device/GameLibraryTest.kt`

**Interfaces:**

- Consumes: Task 1's parsers, Task 2's commands, `capture.Shell`, `ShellUnavailable`, and `ShellSession`, moved from `device/SettingsReader.kt` to `capture/` so both readers share it.
- Produces: `fun interface GameLibrary { suspend fun titles(player: PlayerEntry): List<PlayedTitle> }`; `class ShellGameLibrary(shell: Shell, io: CoroutineDispatcher) : GameLibrary`.

- [ ] **Step 1: Failing tests** with a map shell: `readsEachReadinessReport` (an `ls` listing with two readiness files, a log folder and `ctl.txt` → two titles, `cat` only of the readiness files); `readsCemusCache`; `readsNothingForOtherPlayers` (Eden Duo → empty, no shell call); `readsNothingWithoutShizuku` (`ShellUnavailable` and `SecurityException` → empty, no further calls); `skipsAnUnreadableReport` (a `cat` answering `Permission denied` → that file left out); `readsNothingFromAMissingFolder` (`ls` answering `No such file or directory` → empty).
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** The first package of the player that's in `GAME_LIST_PACKAGES` decides; list, filter names by the readiness regex, `cat` each, parse; stop at the first unavailable shell.
- [ ] **Step 4: Run, expect PASS**; lint. Commit `feat(android): read a player's games through Shizuku`.

### Task 4: Hold the owner's games in the session state

**Files:**

- Create: `app/GameShelf.kt` (the read and its guard, like `ThorWatch`), `app/GamesCopy.kt` (Debug lines and the picker's rows)
- Modify: `app/SessionState.kt` (`SessionEnv.library: GameLibrary`, `SessionState.played: PlayedGames?`), `app/SessionViewModel.kt` (`edit`, the `ReadDevice` branch), `MainActivity.kt` (wiring), `app/DebugReport.kt`
- Test: `app/SessionViewModelTest.kt`, `app/DebugReportTest.kt`

**Interfaces:**

- Produces: `data class PlayedGames(val player: String, val titles: List<PlayedTitle>)`; `fun yourGameRows(played: PlayedGames?, setup: Setup, catalog: Catalog): List<CatalogGame>` (empty unless `played` is for the setup's player; filtered to the setup's console); Debug info section "Your games": one line per title read, its match or "No match", or "Not read" when nothing was read.

- [ ] **Step 1: Failing tests** `listsTheOwnersGamesForThePickedPlayer` (picking Peanuts Native fills `played` with its matched ids); `dropsALateAnswerForAnotherPlayer` (the library answers for player A after the owner picked B: `played` stays B's); `readsNothingWhileTheSameEditKeepsThePlayer`; `readsAgainOnReturnWhenNothingWasRead` (Shizuku started after the pick: `ReadDevice` reads again while `played` is empty); `yourGameRows` empty for another player, a missing read and an empty one, and filtered by console; Debug `listsWhatEachTitleMatched`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** In `edit`, when the setup's player changes, launch the read outside the session lock (like readiness) and apply it only while `setup.player` still names that player. Keep `SessionViewModel` within detekt's function limit.
- [ ] **Step 4: Run, expect PASS**; lint. Commit `feat(android): keep the games the owner has run in the picked player`.

### Task 5: Your games in the game picker

**Files:**

- Modify: `ui/screens/SetupPickers.kt` (`GamePicker`), `res/values/strings.xml`, `DESIGN.md`

- [ ] **Step 1:** Through the impeccable skill: while the search is empty, "Your games" (a label heading) lists `yourGameRows` as pick rows, inside the scrolling list so the top screen's 444 dp never pushes the search off; the first of them takes focus, including when the read lands after the picker opened (focus keyed on the rows, not `Unit`); with no rows the picker is as today, with no heading. Typing filters the search results only.
- [ ] **Step 2:** On the `muninn-thor` emulator, write a readiness file into the stub Peanuts Native's `files` folder over adb and check the picker (screenshot), the focus order with the D-pad, and the empty case.
- [ ] **Step 3:** DESIGN.md's picker paragraph, humanized. Lint and test. Commit `feat(android): list the owner's games first in the game picker`.

### Task 6: A movable run bar whose button always fits

**Files:**

- Create: `android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/BarPlace.kt` (the place math and a tested `BarMover` holding the chosen place and deriving the shown one)
- Modify: `ui/run/RunBar.kt`, `recording/RunService.kt`, `app/RunControl.kt` (`RunView.playerId`), `app/Settings.kt`, `app/SharedPrefsSettings.kt`, test `InMemorySettings`, `DESIGN.md`
- Test: `android/app/src/test/kotlin/io/github/theprismsystem/muninn/app/BarPlaceTest.kt`, settings test

**Interfaces:**

- Produces: `data class BarPlace(val x: Int, val y: Int)`; `fun shownPlace(chosen: BarPlace, bar: IntSize, screen: IntSize): BarPlace` (clamped so the whole bar is on screen; the one function for drags and resizes); `class BarMover(chosen: BarPlace)` with `down(rawX, rawY)`, `move(rawX, rawY): BarPlace` (chosen = chosen at down + raw pointer travel, in screen coordinates, so moving the window never feeds back into the drag) and `chosen`; `fun barPlaceKey(player: String): String`; `Settings.barPlace(player: String): BarPlace?` and `setBarPlace(player: String, place: BarPlace)`; default place `BarPlace(inset, inset)`.

- [ ] **Step 1: Failing tests** `startsAtTheTopLeft`, `keepsASavedPlaceOnScreen` (a place past the right and bottom edges, and one saved on a wider screen), `followsADragInScreenCoordinates`, `growsBackFromTheRightEdge` (chosen at the right edge, the bar grows then shrinks: shown stays on screen and returns to the chosen place), `keysThePlaceByPlayer` (the key function).
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** The window uses gravity top-start at the shown place. A drag on the pill (not its button) reads raw screen coordinates (`pointerInteropFilter`, `MotionEvent.rawX/rawY`) into `BarMover` and moves the window with `updateViewLayout`; drag end saves the chosen place for the player (`RunView.playerId`, filled where `RunView` is built). When the bar's size changes it is clamped again. In `RunBar` the label gets `weight(1f, fill = false)` so the button and clock are measured first: Android measures a wrap-content window at its dialog width first and keeps that width, and a 240 dp label left Start warm-up a sliver.
- [ ] **Step 4: Run, expect PASS**; lint.
- [ ] **Step 5:** On the emulator at the Thor's density (`adb shell wm density 369`; the default 320 dpi gives a 440 dp dialog width and hides the squeeze; `wm density reset` after), record with the camera stand-in and a driver whose release is `vturnip_mrpurple_T31-toasted.adpkg`: Start warm-up is whole before the fix (screenshot the squeeze first) and after it; the bar starts top left, drags, stays on screen through Recording, and opens where it was left for that player. DESIGN.md's run bar paragraph, humanized. Commit `feat(android): start the run bar top left and let the owner move it`.

### Task 7: Docs and a Thor check

- [ ] CLAUDE.md: the widened allow-list, "Your games", the bar's new place and drag, and how to fake a readiness file on the emulator. Humanize.
- [ ] With the maintainer's go-ahead, install on the Thor and check the picker for each of the four players and the bar over a game.
- [ ] `scripts/check-android.sh all` and `scripts/check-base.sh all`. Commit `docs: describe your games and the movable run bar`.
