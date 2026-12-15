# Catalog players Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Catalog the 17 players the maintainer has installed on a Thor, plus the official Dolphin, ARMSX2 and ARMSX1, on twelve new consoles, each with a games list.

**Architecture:** `score games` gains a third source, IGDB, for consoles that neither No-Intro nor Redump covers in a form the command can read (Switch 2, Wii U, DS, Vita). It reads the IGDB credentials from the environment, so they stay on the maintainer's machine. Redump DATs supply the disc consoles. The players go into `catalog/players.json` with driver steps taken from each app's own English UI strings.

**Tech Stack:** TypeScript (scoring CLI, Vitest), JSON catalog files, IGDB API v4 with Twitch client credentials.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md`

## Global Constraints

- The catalog holds names and links only. Never commit DATs, driver files, game files, ROMs, BIOS files or keys (CLAUDE.md, Data rules).
- `IGDB_CLIENT_ID` and `IGDB_CLIENT_SECRET` live in the repository root's `.env`. They are read from the environment by a manual run of `score games`. They never go into the app, the site, CI or a commit, and no output prints them.
- Downloads are untrusted: each DAT zip goes into its own new, empty directory outside the repository, and nothing inside it is run.
- A player goes in only once its own project confirms which consoles it runs. Driver steps name the version they were written for (`catalog/README.md`).
- Games are always picked from a list, never typed (spec, Games).
- Record offers a player only when it renders with Vulkan and has driver steps (`Setup.kt`); the others are listed for browsing.
- No published file may exceed 25 MiB (`scoring/src/cli.ts`, `PAGES_FILE_LIMIT`).
- Coverage floor 80% per part; prose goes through the humanizer skill.

## Review Focus

- IGDB lists some games under a platform with no release on it (Sonic Generations under Switch 2). Only games with a dated release on the platform, on or before the run, are kept. Pinned in Task 1 (`igdb.test.ts`).
- A platform with more than 500 games is read page by page, and a page with fewer than 500 ends the list. Pinned in Task 1.
- When the Twitch sign-in or IGDB fails, the run stops with the HTTP status. The client secret never appears in the error. Pinned in Task 1.
- Running `--igdb` without the two variables is a usage error naming them. A platform that isn't a positive whole number is a usage error too. Pinned in Task 1 (`cli.test.ts`).
- Every console in the committed catalog has a games list, since scoring calls a console with no games "not a console in the catalog". Pinned in Task 2 (`load.test.ts`).

---

### Task 1: IGDB as a games source

**Files:**

- Create: `scoring/src/igdb.ts`, `scoring/src/igdb.test.ts`
- Modify: `scoring/src/games.ts` (move `switchTdbTitles`'s merge into an exported `oncePerId`)
- Modify: `scoring/src/cli.ts` (`USAGE`, `OPTIONS`, the `games` branch)
- Modify: `cspell.config.yaml` (add `igdb` to `words`)
- Test: `scoring/src/games.test.ts`, `scoring/src/cli.test.ts`

**Interfaces:**

- Produces: `oncePerId(titles: readonly string[]): string[]` in `games.ts`, which sorts with `localeCompare`, then keeps the first title for each `slugify` id. `switchTdbTitles` uses it.
- Produces: `igdbTitles(fetcher: Fetcher, credentials: IgdbCredentials, platform: number, releasedBy: Date): Promise<string[]>` and `interface IgdbCredentials { readonly clientId: string; readonly clientSecret: string }` in `igdb.ts`.
- Produces: `score games --igdb <platform id> --source <text> --out <file>`, reading `IGDB_CLIENT_ID` and `IGDB_CLIENT_SECRET` from `deps.env`, with `deps.now()` as `releasedBy`.

- [ ] **Step 1: Write the failing tests**

Fixture games and release dates carry an `id`, as IGDB's do. `igdb.test.ts` uses a fake `Fetcher` that records each call and answers by URL: `https://id.twitch.tv/oauth2/token` gives `{ access_token: "token" }`, and `https://api.igdb.com/v4/games` gives the next page from a queue. Tests:

- "keeps games with a dated release on the platform by the given day": the page holds
  `{ name: "Kept", release_dates: [{ platform: 508, date: 1785801600 }] }`,
  `{ name: "Other platform", release_dates: [{ platform: 6, date: 1320364800 }] }`,
  `{ name: "Later", release_dates: [{ platform: 508, date: 1893456000 }] }`,
  `{ name: "Undated", release_dates: [{ platform: 508 }] }` and
  `{ name: "No dates" }`. With `releasedBy` 2026-12-14T00:00:00Z the result is `["Kept"]`.
- "signs in, then asks for the platform's games": the token call is a `POST` whose body is `client_id=id&client_secret=secret&grant_type=client_credentials`, with `Content-Type: application/x-www-form-urlencoded`. The games call is a `POST` with headers `Client-ID: id` and `Authorization: Bearer token`. Its body is exactly `fields name,release_dates.platform,release_dates.date; where platforms = (508) & game_type = (0,4,8,9,10,11); sort id asc; limit 500; offset 0;`.
- "reads every page": a first page of 500 kept games and a second of 1 give 501 titles, and the second call's body ends `offset 500;`.
- "trims titles and keeps one per id": `" Alpha "` and `"ALPHA"` give `["Alpha"]`, because `oncePerId` sorts first and `localeCompare` puts lowercase first. A name that is empty once trimmed is left out.
- "names the status when the sign-in fails, without the secret": with the secret `"igdb-test-secret-7f3a"`, a 400 from Twitch rejects with `"IGDB sign-in failed: HTTP 400"`, and the message doesn't contain the secret.
- "names the status when IGDB refuses": a 429 on the games call rejects with `"IGDB answered HTTP 429"`.

`games.test.ts`: "oncePerId keeps the first spelling of each id in sorted order": `oncePerId(["Beta", "alpha", "Alpha"])` equals `["alpha", "Beta"]`.

`cli.test.ts`:

- "games reads IGDB with the credentials from the environment": `deps` with env `{ IGDB_CLIENT_ID: "id", IGDB_CLIENT_SECRET: "secret" }` and a fetcher answering as above with one kept game, `"Alpha"` released on platform 508. `main(["games", "--igdb", "508", "--source", "IGDB: Test", "--out", out])` returns 0 and writes `{ source: "IGDB: Test", games: [{ id: "alpha", title: "Alpha" }] }`.
- "games --igdb needs the IGDB credentials": `main(["games", "--igdb", "508", "--source", "x", "--out", out])` with an empty env, and again with both set to `""`, returns 2, and stderr contains `set IGDB_CLIENT_ID and IGDB_CLIENT_SECRET`.
- "games --igdb takes a platform id": with `--source x --out <file>` and the credentials set, `--igdb switch-2` and `--igdb 0` return 2, with stderr containing `--igdb takes an IGDB platform id`.
- Change "games takes exactly one of --dat and --gametdb" to "games takes exactly one source". Add a `--dat a.dat --igdb 508` case, and expect `exactly one of --dat, --gametdb and --igdb`.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `pnpm --filter @muninn/scoring test`
Expected: FAIL. `igdb.ts` and `oncePerId` don't exist, and `--igdb` is an unknown option.

- [ ] **Step 3: Implement**

In `games.ts`, export `oncePerId` and have `switchTdbTitles` return `oncePerId(titles)`. In `igdb.ts`, sign in once. Then page through `https://api.igdb.com/v4/games` with the body above, raising `offset` by 500, until a page has fewer than 500 games. Parse each page with `z.object` (not `strictObject`: IGDB also returns `id` on every game and release date): an array of `{ name: string, release_dates?: { platform?: number, date?: number }[] }`. Keep a game when some release date has `platform === platform` and `date * 1000 <= releasedBy.getTime()`. Return `oncePerId` of the trimmed names. In `cli.ts`, add the `igdb` option and the usage line `score games (--dat <file> | --gametdb <file> | --igdb <platform>) --source <text> --out <file>   (IGDB_CLIENT_ID, IGDB_CLIENT_SECRET for --igdb)`, plus the source check and the two usage errors. Check in this order: exactly one source, then the platform (a positive whole number), then the credentials, treating an empty value as missing, as `access()` does.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `scripts/check-scoring.sh all`
Expected: PASS: lint, typecheck, tests, quality.

- [ ] **Step 5: Commit**

```bash
git add scoring/src cspell.config.yaml
git commit -m "feat(scoring): build games lists from IGDB"
```

### Task 2: Twelve consoles and their games lists

**Files:**

- Modify: `catalog/consoles.json`
- Create: `catalog/games/{switch-2,wii-u,wii,gamecube,ds,ps1,ps2,ps3,psp,vita,xbox,xbox-360}.json`
- Test: `shared/src/catalog/load.test.ts`

**Interfaces:**

- Consumes: Task 1's `score games --igdb`.
- Produces: console ids `switch-2`, `wii-u`, `wii`, `gamecube`, `ds`, `ps1`, `ps2`, `ps3`, `psp`, `vita`, `xbox` and `xbox-360`, which Task 3's players name.

- [ ] **Step 1: Write the failing test**

In `load.test.ts`, add "gives every console in the committed catalog a games list": load the committed catalog and expect each console id from `catalog.consoles` to have at least one game in `catalog.games`.

- [ ] **Step 2: Add the consoles, then run the test to verify it fails**

`consoles.json`, in this order: `switch` "Nintendo Switch", `switch-2` "Nintendo Switch 2", `3ds` "Nintendo 3DS", `ds` "Nintendo DS", `wii-u` "Nintendo Wii U", `wii` "Nintendo Wii", `gamecube` "Nintendo GameCube", `ps3` "Sony PlayStation 3", `ps2` "Sony PlayStation 2", `ps1` "Sony PlayStation", `vita` "Sony PlayStation Vita", `psp` "Sony PlayStation Portable", `xbox-360` "Microsoft Xbox 360", `xbox` "Microsoft Xbox".

Run: `pnpm --filter @muninn/shared test`
Expected: FAIL, naming the first console with no games.

- [ ] **Step 3: Build the games lists**

Redump, for `ps1` (`psx`), `ps2`, `ps3`, `psp`, `gamecube` (`gc`), `wii`, `xbox` and `xbox-360` (`xbox360`): download `http://redump.org/datfile/<system>/` into a new, empty directory under `$CLAUDE_JOB_DIR/tmp`, and unzip it there. Then run `pnpm --filter @muninn/scoring score games --dat <dat> --source "Redump: <the DAT header's name> (<its version>)" --out "$PWD/catalog/games/<console>.json"`.

IGDB, loading only this process's environment from the root `.env`: run `pnpm --filter @muninn/scoring exec tsx --env-file=../.env src/cli.ts games --igdb <id> --source "IGDB: <platform name> (2026-12-15)" --out "$PWD/catalog/games/<console>.json"` for `switch-2` (508), `wii-u` (41), `ds` (20) and `vita` (46).

Expected: each command prints `Wrote N games.` with N in the hundreds or more. Every console has a file: `for c in $(jq -r '.[].id' catalog/consoles.json); do test -s catalog/games/$c.json || echo missing $c; done` prints nothing.

- [ ] **Step 4: Run the tests, then check the published size**

Run: `scripts/check-shared.sh all` and `scripts/check-base.sh all`
Expected: PASS.

Run `score build` against an empty export (`{"exportedAt":"2026-12-14T00:00:00.000Z","sessions":[],"hiddenDevices":[]}`) and `scoring/config.json`, with `--releases` pointing to a file holding `{}`, writing to a new directory under `$CLAUDE_JOB_DIR/tmp`.
Expected: it succeeds, and `catalog.json` is under 25 MiB. Note its size for the PR.

- [ ] **Step 5: Commit**

```bash
git add catalog shared/src/catalog/load.test.ts
git commit -m "feat(catalog): add twelve consoles and their games lists"
```

### Task 3: The players

**Files:**

- Modify: `catalog/players.json` (append the entries below after `peanuts-native`)
- Modify: `cspell.config.yaml` (add to `words`: asterwake, watermelonds, cemu, dolphincs, armsx, nethersx, duckstation, retroarch, ppsspp, xendroid, hakux)
- Test: `shared/src/catalog/load.test.ts`

**Interfaces:**

- Consumes: Task 2's console ids.

Each entry comes from the app's own English UI strings at the version in `writtenFor`, except DuckStation and NetherSX2. Both are closed source; neither documents a way to load a custom driver, so both are listed for browsing. Pocket Native renders only with OpenGL ES. RetroArch 1.22.2 can't load a driver; its master branch gained one in November 2026. RetroArch lists only the catalog consoles whose main Android cores render with Vulkan (PS1, PSP, GameCube, Wii), since Muninn compares Vulkan drivers.

- [ ] **Step 1: Write the failing test**

In `load.test.ts`, add "lists every catalogued player in order": the ids of the committed catalog's players equal
`["eden-duo", "azahar", "peanuts-native", "asterwake", "banana-native", "azahar-rf", "pocket-native", "watermelonds", "cemu", "dolphin", "dolphincs", "aps3e", "armsx3", "nethersx2", "armsx2", "duckstation", "armsx1", "retroarch", "vita3k-plus", "ppsspp-duo", "xendroid-plus", "hakux"]`.

- [ ] **Step 2: Run the test to verify it fails**

Run: `pnpm --filter @muninn/shared test`
Expected: FAIL, the catalog lists only the first three.

- [ ] **Step 3: Add the players**

```json
[
  {
    "id": "asterwake",
    "name": "Asterwake",
    "kind": "native-port",
    "consoles": ["switch-2", "switch"],
    "packages": ["dev.asterwake.android"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open Asterwake's Settings, then GPU driver.",
        "If the driver isn't listed, tap Install…, then Pick a zip… and choose the driver's zip.",
        "Pick the driver in the list.",
        "Relaunch the game."
      ],
      "writtenFor": "1.0.13"
    }
  },
  {
    "id": "banana-native",
    "name": "Banana Native",
    "kind": "native-port",
    "consoles": ["switch-2"],
    "packages": ["dev.bananative.android"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open Banana Native's Settings, then GPU driver.",
        "If the driver isn't listed, tap Install…, then Pick a zip… and choose the driver's zip.",
        "Pick the driver in the list.",
        "Relaunch the game."
      ],
      "writtenFor": "0.3.54"
    }
  },
  {
    "id": "azahar-rf",
    "name": "Azahar RF",
    "kind": "emulator",
    "consoles": ["3ds"],
    "packages": ["io.github.rfandango.azahar"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "In Azahar RF's Settings > Graphics, set Graphics API to Vulkan.",
        "Open GPU Driver Manager, install the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "9399f2793"
    }
  },
  {
    "id": "pocket-native",
    "name": "Pocket Native",
    "kind": "native-port",
    "consoles": ["3ds"],
    "packages": ["io.github.pocketnative"],
    "renderers": ["opengl"],
    "customDrivers": null
  },
  {
    "id": "watermelonds",
    "name": "WatermelonDS",
    "kind": "emulator",
    "consoles": ["ds"],
    "packages": ["me.magnum.melondualds"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "With no game running, open WatermelonDS's Settings, then Video, and set Renderer to Vulkan.",
        "Under Vulkan driver, tap Import custom driver and pick the driver's zip if it isn't installed.",
        "Set Graphics driver to the driver.",
        "Relaunch the game."
      ],
      "writtenFor": "0.8.0"
    }
  },
  {
    "id": "cemu",
    "name": "Cemu",
    "kind": "emulator",
    "consoles": ["wii-u"],
    "packages": ["info.cemu.cemu"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open Cemu's Settings, then Graphics settings, then Custom drivers.",
        "Tap + to install the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "0.5.2"
    }
  },
  {
    "id": "dolphin",
    "name": "Dolphin",
    "kind": "emulator",
    "consoles": ["gamecube", "wii"],
    "packages": ["org.dolphinemu.dolphinemu"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "With no game running, open Dolphin's settings, then Graphics Settings, and set Video Backend to Vulkan.",
        "Tap GPU Driver, then Install driver, and pick the driver's zip. Dolphin holds one custom driver at a time, so install the zip again each time you switch to it.",
        "Relaunch the game."
      ],
      "writtenFor": "2609b"
    }
  },
  {
    "id": "dolphincs",
    "name": "DolphinCS",
    "kind": "emulator",
    "consoles": ["gamecube", "wii"],
    "packages": ["com.joeyos.dolphinemu"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "With no game running, open DolphinCS's settings, then Graphics Settings, and set Video Backend to Vulkan.",
        "Tap GPU Driver, then Install driver, and pick the driver's zip. DolphinCS holds one custom driver at a time, so install the zip again each time you switch to it.",
        "Relaunch the game."
      ],
      "writtenFor": "2609b-18"
    }
  },
  {
    "id": "aps3e",
    "name": "aPS3e",
    "kind": "emulator",
    "consoles": ["ps3"],
    "packages": ["aenu.aps3e"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open aPS3e's Settings, then Video, then Vulkan.",
        "Turn on Use Custom Driver.",
        "Tap Custom Driver Library Path, add the driver's zip with Add Custom Driver if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "2.44"
    }
  },
  {
    "id": "armsx3",
    "name": "ARMSX3",
    "kind": "emulator",
    "consoles": ["ps3"],
    "packages": ["com.armsx3", "com.armsx3.play"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "In ARMSX3, open App Settings, then the Renderer tab, and set Graphics API to Vulkan under Display & Resolution.",
        "Tap Import to add the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "1.8.2"
    }
  },
  {
    "id": "nethersx2",
    "name": "NetherSX2",
    "kind": "emulator",
    "consoles": ["ps2"],
    "packages": ["xyz.aethersx2.android"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": null
  },
  {
    "id": "armsx2",
    "name": "ARMSX2",
    "kind": "emulator",
    "consoles": ["ps2"],
    "packages": ["com.armsx2", "com.armsx2.nightly"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "In ARMSX2, open Settings, then the Renderer tab, and set Graphics API to Vulkan under Display & Resolution.",
        "Tap Import to add the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "3.0.3"
    }
  },
  {
    "id": "duckstation",
    "name": "DuckStation",
    "kind": "emulator",
    "consoles": ["ps1"],
    "packages": ["com.github.stenzek.duckstation"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": null
  },
  {
    "id": "armsx1",
    "name": "ARMSX1",
    "kind": "emulator",
    "consoles": ["ps1"],
    "packages": ["com.nanodata.armsx"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "In ARMSX1, open Settings, then the Video tab, and set Graphics backend to Vulkan.",
        "Tap Import to add the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "0.7.1"
    }
  },
  {
    "id": "retroarch",
    "name": "RetroArch",
    "kind": "emulator",
    "consoles": ["ps1", "psp", "gamecube", "wii"],
    "packages": ["com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": null
  },
  {
    "id": "vita3k-plus",
    "name": "Vita3K+",
    "kind": "emulator",
    "consoles": ["vita"],
    "packages": ["org.vita3kplus.emulator"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "Open Vita3K+'s Settings, then Graphics, and set Backend Renderer to Vulkan.",
        "Under Custom GPU Driver, tap Install Driver and pick the driver's zip if it isn't installed.",
        "Pick the driver under Custom GPU Driver.",
        "Relaunch the game."
      ],
      "writtenFor": "1.4"
    }
  },
  {
    "id": "ppsspp-duo",
    "name": "PPSSPP Duo",
    "kind": "emulator",
    "consoles": ["psp"],
    "packages": ["org.ppsspp.ppssppduo"],
    "renderers": ["vulkan", "opengl"],
    "customDrivers": {
      "steps": [
        "In PPSSPP Duo's Settings > Graphics, set Backend to Vulkan.",
        "Open Tools > Developer tools > Graphics, then AdrenoTools driver manager.",
        "Tap Install custom driver... if the driver isn't listed, then tap Select under it and Restart.",
        "Relaunch the game."
      ],
      "writtenFor": "0.13.0"
    }
  },
  {
    "id": "xendroid-plus",
    "name": "Xendroid+",
    "kind": "emulator",
    "consoles": ["xbox-360"],
    "packages": ["xendroid.compose.fork"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open Xendroid+'s Settings, then Driver and Vulkan, and tap the button beside Custom Vulkan driver.",
        "If the driver isn't installed, tap Manage drivers, then Import ZIP and pick the driver's zip.",
        "Pick the driver in the list.",
        "Relaunch the game."
      ],
      "writtenFor": "0.5.1"
    }
  },
  {
    "id": "hakux",
    "name": "hakuX",
    "kind": "emulator",
    "consoles": ["xbox"],
    "packages": ["com.rfandango.haku_x"],
    "renderers": ["vulkan"],
    "customDrivers": {
      "steps": [
        "Open hakuX's Settings, then GPU driver.",
        "Tap Add a driver and pick the driver's zip if it isn't listed, then select it.",
        "Relaunch the game."
      ],
      "writtenFor": "1.3.0"
    }
  }
]
```

- [ ] **Step 4: Run the checks**

Run: `scripts/check-shared.sh all`, `scripts/check-scoring.sh test` and `scripts/check-base.sh all`
Expected: PASS. The committed catalog loads, and every player's consoles are in `consoles.json`.

- [ ] **Step 5: Commit**

```bash
git add catalog/players.json shared/src/catalog/load.test.ts cspell.config.yaml
git commit -m "feat(catalog): add nineteen players"
```

### Task 4: Docs

**Files:**

- Modify: `catalog/README.md` (the games sources and "Not catalogued yet")
- Modify: `docs/superpowers/specs/2026-12-10-muninn-design.md` (Games, Left to the builder)
- Modify: `CLAUDE.md` (the `games` command)
- Modify: `PRODUCT.md` (the players in scope)

- [ ] **Step 1: Update the docs**

`catalog/README.md`: replace "from one of two sources" with the four sources, and add example commands for `--dat` with a Redump DAT and for `--igdb`. Keep URLs in backticks. Say that Redump DATs carry no parent/clone data, so a game renamed between regions is listed once per name. No-Intro DATs cover consoles such as the 3DS. Redump DATs from redump.org cover the disc consoles. GameTDB covers the Switch. IGDB covers the Switch 2, Wii U, DS and Vita, using `--igdb <platform id>` (508, 41, 20, 46) with `IGDB_CLIENT_ID` and `IGDB_CLIENT_SECRET` from a Twitch developer app in the environment. Say that IGDB keeps only games released on that platform, and that the credentials stay on the machine that runs the command. "Not catalogued yet" lists GameNative and DroidDeck, which need a PC games list. After "A player lists every console it runs", add that a frontend such as RetroArch lists the consoles whose cores render with Vulkan.

Spec Games: console games come from lists built from No-Intro and Redump DATs, GameTDB for the Switch, and IGDB for consoles that no DAT the command reads covers. Redump lists keep one title per name, since Redump has no parent/clone data.

`PRODUCT.md` (the scope list at line 95): add Dolphin, DolphinCS and Pocket Native, and say GameNative and DroidDeck come later with a PC games list. Left to the builder: "Where game titles come from for PC."

`CLAUDE.md`: `games` builds a games list from a No-Intro or Redump DAT (`--dat`), a GameTDB database (`--gametdb`) or IGDB (`--igdb <platform id>`, with `IGDB_CLIENT_ID` and `IGDB_CLIENT_SECRET` set).

Run the new prose through the humanizer skill.

- [ ] **Step 2: Check and commit**

Run: `scripts/check-base.sh all`
Expected: PASS.

```bash
git add catalog/README.md docs/superpowers/specs/2026-12-10-muninn-design.md CLAUDE.md PRODUCT.md
git commit -m "docs: list the new games sources and players"
```
