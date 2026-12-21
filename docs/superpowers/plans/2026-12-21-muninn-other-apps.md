# Other apps implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An owner can record a session in a player Muninn doesn't know, and the maintainer gets a pull request that asks for it.

**Architecture:** Record lists installed apps whose APKs hold libadrenotools' hook libraries. A session in one of them carries the player id `other` and an `app` field with the package, the name and the libraries found. The hourly check holds it, and moves it on once a catalog player has its package. The nightly job counts the held requests and a second job, which holds no API token, opens a pull request with draft catalog entries.

**Tech stack:** Zod, TypeScript, Cloudflare Workers and D1, GitHub Actions and its REST and GraphQL APIs, Kotlin, Jetpack Compose.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md`. Beans: epic `muninn-ay3o` (`muninn-u13u`, `muninn-dpfl`) and `muninn-mwit`. The spike's results are in `muninn-loz1`.

## Global constraints

- The server is the authority on validation. The app checks too, only to give early feedback.
- Store device identifiers only as a keyed hash. Never log or publish a raw device ID. A pull request names no device and no pseudonym, only how many devices asked.
- Never commit or host driver binaries, game files, ROMs, BIOS files or keys.
- All prose goes through the humanizer's full process before it's committed, and all interface work through impeccable. No em or en dashes.
- New code is written test-first. Each part keeps 80% coverage.
- Actions are pinned to SHAs. Workflow values that a phone could have written reach a step only through a file or `env`, never through `${{ }}` inside `run`.
- Test fixtures are made up. They name no app from anyone's Thor.

## Decisions

1. **An app counts when an APK of its, split APKs included, holds `libhook_impl.so` or `libmain_hook.so` under `lib/`.** The spike found no ordinary app that does. `libadrenotools.so` alone doesn't count.
2. **`other` is a reserved player id.** A session has it exactly when it has an `app`. A session whose package a catalog player has is checked as that player, as long as the player runs the session's console with its drivers. If it doesn't, the session stays a request, so its file is kept.
3. **A request is held, never refused, for its player alone.** Every other rule applies: a wrong console, game, driver source or frame time still refuses it.
4. **The hourly check moves a held request on** once its package is in the catalog: it becomes a session of that player, accepted or held under the usual median check. When that player doesn't run the console or can't load the drivers, the session stays held and the run's log says why.
5. **Closing or merging a request pull request settles its packages.** The job never asks again for a package that one of its earlier pull requests named, and it opens nothing while one is open.
6. **`GITHUB_TOKEN` is enough.** CI doesn't run on its pull requests until a person approves the runs or pushes, and every draft needs a person's edit anyway. The commit goes through `createCommitOnBranch`, so GitHub signs it, as the ruleset requires. The owner has to turn on "Allow GitHub Actions to create and approve pull requests".
7. **A draft can't be merged as it is.** Its driver steps start with `TODO`, and catalog validation refuses that. `shared/src/catalog/load.test.ts` also pins the player ids, so the pull request's text says to add the new id there.

## Copy

| Where                       | Text                                                                                                                                                                                                          |
| --------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Last row of the players     | "Other app", with "Not in this list" at its right                                                                                                                                                             |
| App picker, title           | "Choose the app"                                                                                                                                                                                              |
| App picker, reading         | "Looking for apps that can load a driver"                                                                                                                                                                     |
| App picker, under the rows  | "These apps carry the library that loads custom drivers. If yours isn't here, ask for it on GitHub. PC launchers show up too, but Muninn has no PC games yet."                                                |
| App picker, none            | "No other app on this Thor carries the library that loads custom drivers. If yours should be here, ask for it on GitHub."                                                                                     |
| Console picker, title       | "Which console does it run?"                                                                                                                                                                                  |
| Switch steps                | "Open the app's settings and find its GPU driver setting."; "Pick the driver there. Add its zip first if it isn't listed."; "Relaunch the game."                                                              |
| Steps note                  | "Muninn doesn't know this app's menus, so these steps are general."                                                                                                                                           |
| Done, an app request        | "Vita Next isn't in Muninn's catalog yet, so this session is held until it's added. To ask for it, Muninn may post the app's name, package name, version and console on GitHub, with how many Thors sent it." |
| Sent list, held request     | "Held until Vita Next is in the catalog."                                                                                                                                                                     |
| Privacy line, both sessions | "Muninn sends the game, the player and its version, the drivers, the target and your answers, with the temperatures and the Thor's model, GPU, Android build, and performance, fan and clock settings."       |
| Privacy line, recorded adds | "It also sends each run's frame times, which stay private."                                                                                                                                                   |
| Privacy line, typed adds    | "It also sends the numbers you typed."                                                                                                                                                                        |
| Sent list, app now listed   | "Held for the maintainer to check."                                                                                                                                                                           |
| Privacy line, both end      | "Once accepted, the session is published under a made-up name for this Thor. The server keeps only a keyed hash of its ID."                                                                                   |

## Review focus

1. Two installed apps share a label, as forks do. The picker tells them apart by package, and each request keeps its own.
2. The app was updated or removed between Start and Submit. The session keeps the package, name and version it had at Start.
3. A phone sends an app name with Markdown, an @mention or a link, or a version that is a sentence. The pull request shows the name as plain text, leaves the version out, and nobody is notified.
4. A request sent before its player joined the catalog, then hidden by the maintainer. It isn't counted, moved on or proposed.
5. The maintainer closes the pull request. The next night opens no new one for the same apps.

---

### Task 1: A session that names its app

**Files:**

- Modify: `shared/src/runs/schema.ts`, `shared/src/catalog/schema.ts`, `shared/src/catalog/validate.ts`, `shared/src/index.ts` and their tests
- Create: `shared/fixtures/submission-other-app.json`
- Modify: `scoring/src/rules.ts`, `scoring/src/check.ts` and their tests

**Interfaces:**

- Produces, in `@muninn/shared`:

```ts
/** The player id of a session whose app isn't in the catalog. */
export const OTHER_PLAYER = "other";
/** libadrenotools' hooks. An app that has either of the first two can load a custom driver. */
export const DRIVER_LIBRARIES = [
  "libhook_impl.so",
  "libmain_hook.so",
  "libfile_redirect_hook.so",
  "libgsl_alloc_hook.so",
] as const;
export const requestedAppSchema = z.strictObject({
  package: androidPackage, // from catalog/schema.ts, now exported and capped at 255 characters
  name: label,
  libraries: z.array(z.enum(DRIVER_LIBRARIES)).min(1).max(DRIVER_LIBRARIES.length),
});
export type RequestedApp = z.infer<typeof requestedAppSchema>;
```

and `app: requestedAppSchema.nullable().optional()` among `submissionFields`.

- Produces, in `scoring/src/rules.ts`: `RuleCatalog.packages: Readonly<Record<string, string>>` (package to player id), `playerIssues(session: Identity, rules: RuleCatalog): Issue[]`, split out of `catalogIssues`, where `Identity` is `{ player: string; console: string; app?: RequestedApp | null | undefined; runs: readonly { driver: DriverRef }[] }`, which a submission and a stored record both fit; and `identified<T extends Identity>(session: T, rules: RuleCatalog): T`, which swaps the id and drops `app` only when `playerIssues` finds nothing against that player.

- [ ] **Step 1: Write the failing tests**

`schema.test.ts`: the new fixture parses. One with a package "not a package", an empty `libraries` or an unknown library is refused. `validate.test.ts`: a player with the id `other` is refused, and so is a player whose driver steps contain one that starts with `TODO`.

`rules.test.ts`:

- `takes a session in an app the catalog lacks`
- `refuses "other" without an app, and an app beside a catalog player`
- `refuses an app without a hook library` (only `libgsl_alloc_hook.so`)
- `still refuses its console, game and driver source`
- `identifies a package the catalog has`: the player id replaces `other` and `app` is gone
- `keeps a request whose player doesn't run its console, or can't load custom drivers`
- `doesn't find a package named constructor on the object prototype`

`check.test.ts`: `holds a session in an app the catalog lacks`, with a record that keeps `app`, and `checks a package the catalog has as its player`, which is accepted.

- [ ] **Step 2: Run them, expect FAIL on the missing names, then implement**

`checkSession` calls `identified` on the parsed submission before the rules. A session still `other` after that is held whatever `holdCheck` says.

- [ ] **Step 3: Run `scripts/check-shared.sh all` and `scripts/check-scoring.sh all`, expect exit 0, and commit**

`feat(scoring): hold sessions in apps the catalog lacks`

### Task 2: Moving a held request on

**Files:**

- Create: `scoring/src/settle.ts`, `scoring/src/settle.test.ts`
- Modify: `scoring/src/intake.ts`, `scoring/src/cli.ts`, `api/src/intake.ts`, `api/src/admin.ts`, `shared/src/api/schema.ts`, `api/README.md` and their tests

**Interfaces:**

- Consumes: `identified`, `playerIssues`, `OTHER_PLAYER`.
- Produces: `settleRequests(intakeAccess: ApiAccess, exported: RunExport, rules: RuleCatalog, pool: Session[]): Promise<{ settled: number; waiting: { id: string; reason: string }[]; failed: { id: string; reason: string }[] }>`, and the same three fields on `IntakeSummary` (its `failed` list is shared).
- `heldSessionSchema` gains `app: requestedAppSchema.nullable()`, and `score held` prints its name and package.

- [ ] **Step 1: Write the failing API tests**

`intake.test.ts`: `POST /v1/intake/sessions/<id>` on a held session whose stored player is `other`:

- takes an accepted or held record with a catalog player
- answers 409 for a record still `other`, and for a refusal, which would delete the file
- answers 409 for a held session of a catalog player, as today
- answers 400 for another device's record

`moderation.test.ts`: approving a held request answers 409 with "This session's app isn't in the catalog yet."; approving a hidden one makes it `held`; `GET /v1/admin/held` gives its `app`.

- [ ] **Step 2: Write the failing settle and intake tests**

- `moves a request to the player that now has its package`, reporting `accepted` and adding it to the pool. The report's record is the stored session without `submittedAt` and `status`, which the Worker's strict schema refuses, so the test's fake API parses every report with `intakeResultSchema`.
- `holds one that is far from the other devices' median`
- `leaves a request held when its player doesn't run the console`, listed in `waiting`
- `leaves hidden sessions and hidden devices alone`
- `keeps going when one report fails`
- `runs with no pending sessions`: `runIntake` now exports before it looks at the pending page

- [ ] **Step 3: Implement both, and print `Moved <n> request(s) to a catalog player.` and each waiting one**

The update is one statement, so a race can't move a session twice:

```sql
UPDATE sessions SET status = ?, record = ?, hold_pairs = ?
WHERE id = ? AND (status = 'pending' OR (status = 'held' AND json_extract(record, '$.player') = 'other'))
```

- [ ] **Step 4: Run `scripts/check-api.sh all` and `scripts/check-scoring.sh all`, expect exit 0, and commit**

`feat(api): score held requests once their app is in the catalog`

### Task 3: The nightly pull request

**Files:**

- Create: `scoring/src/requests.ts`, `scoring/src/propose.ts` and their tests
- Modify: `scoring/src/cli.ts`, `scoring/package.json` (adds `prettier`), `.github/workflows/nightly.yml`

**Interfaces:**

- Produces:

```ts
export interface PlayerRequest {
  readonly package: string;
  /** The name most devices gave it, then the first in alphabetical order. */
  readonly name: string;
  readonly consoles: readonly string[];
  readonly versions: readonly string[];
  readonly devices: number;
  readonly sessions: number;
}
/** Held requests from visible devices, most devices first, at most 20. */
export function playerRequests(runExport: RunExport, catalog: Catalog): PlayerRequest[];
/** The catalog's players with a draft for each request at the end. */
export function withDrafts(
  players: readonly Player[],
  requests: readonly PlayerRequest[],
): Player[];
export function proposePlayers(input: {
  readonly requests: readonly PlayerRequest[];
  readonly playersFile: string; // the text of catalog/players.json
  readonly repository: string;
  readonly sha: string;
  readonly token: string;
  /** "<run id>-<attempt>", which names the branch. */
  readonly run: string;
  readonly fetcher: Fetcher;
}): Promise<{ readonly opened: string } | { readonly skipped: string }>;
```

- `score requests --export <file> --catalog <dir> --releases <file> --out <file>` and `score propose --requests <file> --catalog <dir>`, which reads `GITHUB_TOKEN`, `GITHUB_REPOSITORY`, `GITHUB_SHA`, `GITHUB_RUN_ID` and `GITHUB_RUN_ATTEMPT`.

- [ ] **Step 1: Write the failing request tests**

- counts devices once each, lists consoles in catalog order, and lists each version once, newest session first, at most 5
- a version is kept only when `publishedVersion` takes it, since a phone can send any text
- leaves out hidden devices, hidden sessions, sessions naming a release its source never published, and packages the catalog has by now
- a draft has a slug from the name, or from the package when the name has no letters a slug takes; a second one with the same slug gets the package's last part added
- a draft is an `emulator` with `["vulkan"]`, its package, and the one step `TODO: say how to pick a driver in <name>`; `writtenFor` is the first version kept, or "TODO" without one

- [ ] **Step 2: Write the failing proposal tests, with a fake GitHub**

- opens nothing without requests, or while a pull request from a `bot/players-` branch of this repository is open
- leaves out packages that an earlier one named in `<!-- package: ... -->`, on the second page of GitHub's list too (it follows the `Link` header, as `releases.ts` does), and ignores pull requests from forks and other authors
- creates `bot/players-<run id>-<attempt>` at the given commit, commits `catalog/players.json` with `createCommitOnBranch`, then opens "feat(catalog): add requested players"
- the committed file differs from the current one only by the added entries: `formatted(current)` equals `current`
- the body puts every name and version in a code span, with backticks and line breaks taken out, so `@someone` and `[a](https://b.example)` stay text
- deletes its branch when the pull request can't be opened, and says to turn on the repository setting on a 403

- [ ] **Step 3: Implement, then add the job**

The `publish` job runs `score requests` as its last step, after the site is published, so a failure there can't hold up the results. It hands the file on as the job output `requests`. The new job `request-players` needs it, runs only when it isn't `[]`, and has `contents: write` and `pull-requests: write`, no environment and no API token. It writes the output to a file through `env` and runs `score propose`.

- [ ] **Step 4: Run `scripts/check-scoring.sh all` and `scripts/check-base.sh all`, expect exit 0, and commit**

`feat(scoring): open a pull request for requested players`

### Task 4: Recording an app

**Files:**

- Create: `device/DriverApps.kt`, `session/OtherApp.kt` under `android/app/src/main/kotlin/io/github/theprismsystem/muninn/`
- Test: `device/DriverAppsTest.kt`, `session/OtherAppTest.kt`, `session/SubmissionTest.kt`, `app/SessionViewModelTest.kt`, `submit/StatusTextTest.kt`
- Modify: `session/Setup.kt`, `session/Edits.kt`, `session/Flow.kt`, `session/Start.kt`, `session/Submission.kt`, `app/SessionState.kt`, `app/SessionViewModel.kt`, `app/RecordViews.kt`, `submit/StatusText.kt`, the code behind `sentRows`, `device/AndroidDeviceFacts.kt`

**Interfaces:**

- Produces:

```kotlin
/** The hook libraries among an APK's native files, whatever the ABI. Empty when a file can't be read. */
fun driverLibraries(apks: List<File>): Set<String>

data class DriverApp(val packageName: String, val name: String, val libraries: Set<String>)
/** Launchable apps that can load a custom driver, by name then package, less Muninn's own. */
fun interface DriverApps { fun list(): List<DriverApp> }

const val OTHER_PLAYER = "other"
@Serializable
data class RequestedApp(
    @SerialName("package") val packageName: String,
    val name: String,
    val libraries: List<String>,
)
fun Setup.withApp(app: DriverApp, console: String): Setup
/** The catalog with [app] as its player "other", which runs every console. Unchanged for null. */
fun Catalog.withApp(app: RequestedApp?): Catalog
```

- `Setup.app: RequestedApp? = null`, `SessionInfo.app: RequestedApp? = null` and `app: RequestedApp? = null` on both submissions. `SessionState.catalog: Catalog?` is the live catalog with the session's app, or else the setup's. Every Record screen and the view model read that instead of `data.catalog`. `SessionViewModel.edit` looks up the installed version before the state changes, so it uses `data.catalog.withApp(setup.app)` with the new setup.
- `SessionState.apps: List<DriverApp>?` is null until read. `SessionAction.FindApps` reads it off the main thread.

- [ ] **Step 1: Write the failing tests**

- `driverLibraries` finds the hooks in a base APK, in a split APK and under `lib/x86_64`; ignores a file of that name outside `lib/`; returns nothing for `libadrenotools.so` alone and for a broken zip
- the list leaves out catalog packages and Muninn's own
- `withApp` keeps the game only when the console stays the same; `withPlayer` clears the app
- `playerChoices` never offers `other`
- the app's name goes through `publishable`, and one that comes out empty becomes the package name
- a session keeps its app through `SessionStore`, and a session file without one still loads
- the submission matches `submission-other-app.json`; a normal one has no `app`
- changing from one app to another reads the second one's version, and Start is on
- Start works with an app: its version is read from its package, and the recorder gets that package
- the switch steps and their note are the general ones
- a held request reads "Held until Vita Next is in the catalog." while no catalog player has its package, and "Held for the maintainer to check." once one does; its row shows the app's name

- [ ] **Step 2: Run them, expect FAIL, implement, run again**

Run, in `android/`: `./gradlew :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 3: Run `scripts/check-android.sh all`, expect exit 0, and commit**

`feat(android): record a session in an app the catalog lacks`

### Task 5: The screens and the privacy lines

**Files:**

- Modify: `ui/screens/SetupPickers.kt`, `ui/screens/SetupScreen.kt`, `ui/screens/DoneScreen.kt`, `res/values/strings.xml`, `DESIGN.md`

**Interfaces:**

- Produces: `Picker.Apps` and `Picker.AppConsole(app: DriverApp)`. B goes from the console to the apps, then to the players.

- [ ] **Step 1: Build the pickers and the lines through impeccable**

An app row shows the name with its package at the right in caption size. The console picker lists the catalog's consoles that have games. Every line comes from the copy table. For an app request, the Done line takes the place of the one that says what the session counts toward (`counts_toward`).

- [ ] **Step 2: Check it on the `muninn-thor` emulator**

Install a stub APK that has a launcher activity and an empty `lib/x86_64/libhook_impl.so`. Pick it by D-pad and by touch, record and type a session, and look at Done at font scale 1.3 and at 369 dpi. Uninstall the stub: the picker shows its empty text.

- [ ] **Step 3: Run `scripts/check-android.sh all`, expect exit 0, and commit**

`feat(android): choose an app the catalog lacks`

### Task 6: Docs and staging

**Files:**

- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md`, `README.md`, `CLAUDE.md`

- [ ] **Step 1: Write them through the full humanizer process**

The spec: the player row, what a run stores, the hourly check and the nightly job. The README: recording an app that isn't listed, and what Muninn sends and publishes for it. `CLAUDE.md`: the reserved id, the two `score` commands, the job, the repository setting and how a closed pull request settles its apps.

- [ ] **Step 2: Run `scripts/check-base.sh all`, expect exit 0, and commit**

`docs: explain recording other apps`

After the merge and the staging deploy, send one request from the emulator to staging and run the staging check by hand (`gh workflow run intake.yml`). The app should show `Held until <name> is in the catalog.`
