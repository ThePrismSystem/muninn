# Muninn website implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A read-only results website in `site/`, built every night from the published
dataset and served as static files by the `muninn-thor` Worker.

**Architecture:** An Astro project in the pnpm workspace with static output and no client
framework. Pure TypeScript in `site/src/lib/` turns `dataset.json` and `catalog.json` into
view models; Astro pages and components render them in the Splits Board world from
`DESIGN.md`. The nightly job builds the site with the real data and deploys `site/dist`
with `site/wrangler.jsonc`, the data files copied into `dist/data`.

**Tech Stack:** Astro 7 (static), TypeScript ~6.0, Zod 4 through `@muninn/shared`,
Vitest 4.1.12, `@fontsource-variable/archivo` and `@fontsource-variable/azeret-mono`,
`node-html-parser` for build tests, Cloudflare Workers static assets.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (What people see, Approaches
considered: Website, Architecture). Design: `DESIGN.md`, `PRODUCT.md`,
`.impeccable/surfaces/site.md`, mockups `.impeccable/mocks/source/SiteHome.dc.html` and
`SitePlayer.dc.html`.

## Global Constraints

- Node from `.nvmrc` (24), pnpm workspace, TypeScript ~6.0, Zod 4, Vitest 4.1.12.
- Static output only. No server code, no client framework, no client JavaScript: the
  driver graph switch and "Show all" work with form controls and CSS.
- "The app and the site show the same views from the same dataset." The site reads only
  `dataset.json` and `catalog.json` and never changes them.
- "The website opens on results. Each player and game has its own page with a link
  preview that names the leading driver."
- "Drivers built for another GPU, and drivers still short of three devices, are listed
  but not ranked." Three is `dataset.config.minDevices`, never a literal.
- Light and dark themes follow `prefers-color-scheme`. Every token comes from the
  `DESIGN.md` front matter; light uses the `paper-*` partners.
- DESIGN.md's named rules hold: One Job, Gold Is Earned, Arrow And Sign (U+2212 for
  minus), Measured In Mono, Size Is Hierarchy, Seams Not Shadows. No cards, no
  progress bars, no uppercase labels.
- All copy goes through the humanizer rules: no em or en dashes, sentence case.
- All visual work goes through the impeccable skill: read its craft floor before UI edits
  and check rendered pages at 360px, 390px and 1280px in both themes.
- The site shows device counts only; it never shows a pseudonym or device key.
- Workers static assets serve at most 20,000 files per deploy and 25 MiB a file.
- One-time raw-data download links are out of scope; they get their own plan.

## Review Focus

1. The empty dataset, which is what production has today: the home page says no results
   are in yet, no player pages are built, and the build passes. Task 6's build test
   builds `fixtures/empty`.
2. A result naming a console, player, game or driver source the catalog no longer has:
   the page shows the id instead of failing the build. Task 2's view tests.
3. Null numbers (a driver not linked to stock, a game with no frame rate measured): rows
   show "n/a" and never "NaN%". Task 2's format tests.
4. A player under two consoles and in both GPU groups: each combination has its own URL,
   and the GPU switch on a page with no counterpart in the other group links to that
   group's home. Task 2's `groupLinks` tests.
5. A 360px phone with long driver names and a player with dozens of games: nothing
   overflows the page; the game table scrolls inside its own container. Task 7's
   rendered check.

---

### Task 1: The site package and its checks

**Files:**

- Create: `site/package.json`, `site/astro.config.mjs`, `site/tsconfig.json`,
  `site/vitest.config.ts`, `site/src/pages/index.astro` (placeholder, replaced in Task 4),
  `site/src/lib/data.ts`, `site/src/lib/data.test.ts`, `site/fixtures/sample/dataset.json`,
  `site/fixtures/sample/catalog.json`, `site/fixtures/empty/dataset.json`,
  `site/fixtures/empty/catalog.json`, `scripts/check-site.sh`, `.github/workflows/site.yml`
- Modify: `pnpm-workspace.yaml`, `knip.json`, `cspell.config.yaml`, `.prettierrc.mjs` (or the
  root Prettier config file), root `package.json`, `codecov.yml`,
  `.github/repo-standards.json`, `eslint.config.js`, `pnpm-lock.yaml`

**Interfaces:**

- Produces:
  - `interface SiteData { dataset: Dataset; catalog: PublishedCatalog; sample: boolean }`
  - `const SAMPLE_DATA_DIR: string` (absolute path of `site/fixtures/sample`)
  - `function loadSiteData(dir?: string): SiteData`, defaulting to
    `process.env.MUNINN_DATA_DIR`, then `SAMPLE_DATA_DIR`. Memoized per directory.
    `sample` is true when the resolved directory is `SAMPLE_DATA_DIR`.

- [ ] **Step 1:** Scaffold `@muninn/site` (private, type module) with scripts `dev`,
      `build` (`astro build`), `typecheck` (`astro check`), `lint` (`eslint . --max-warnings
0`), `test`, `test:coverage`, `spell` (`cspell "**/*.{ts,astro,md,json}" --no-progress`).
      Dependencies: `astro`, `@muninn/shared`, the two Fontsource packages, `zod`. Dev:
      `@astrojs/check`, `node-html-parser`. Root dev: `prettier-plugin-astro`, registered in
      the Prettier config. `astro.config.mjs`: `output: "static"`, `site:
"https://muninn-thor.theprismsystem965.workers.dev"`, `trailingSlash: "always"`,
      `build.format: "directory"`. Add `site` to the workspace, a knip workspace (Astro
      plugin, vitest entry), the ESLint ignore for `**/.astro/**`, and words to cspell.
- [ ] **Step 2:** Write the fixtures. `fixtures/sample` is a small catalog (two consoles,
      four players including one native port and one player under both consoles, three
      driver sources, Thor models in both GPU groups, a few games, releases with URLs) and
      a dataset whose results cover: a driver recommendation, a stock recommendation, a
      `none` recommendation, a maintainer-tested driver, an unverified driver, a flagged
      game, a driver not for this GPU, a driver short of devices, a game with null frame
      rates, and both GPU groups. `fixtures/empty` is the same catalog with `results: []`.
- [ ] **Step 3: Write the failing tests** in `data.test.ts`:
  - `loadSiteData()` with no env returns parsed data with `sample: true` and the
    fixture's result count.
  - `loadSiteData(<fixtures/empty>)` returns `results: []` and `sample: false`.
  - A directory with a `dataset.json` that breaks the schema throws an error whose
    message names `dataset.json`.
  - A missing directory throws an error naming the path.
- [ ] **Step 4:** Run `pnpm --filter @muninn/site test`. Expected: FAIL, `loadSiteData` is
      not defined.
- [ ] **Step 5:** Implement `data.ts` with `datasetSchema` and `publishedCatalogSchema`.
- [ ] **Step 6:** `scripts/check-site.sh` as `typescript_main site "lint typecheck test
quality" "$@"`; `site.yml` with jobs `site-lint`, `site-typecheck`, `site-test`
      (Codecov flag `site`, `site/coverage/lcov.info`) and `site-quality`, copied from
      `scoring.yml`. Add the `site` flag to `codecov.yml` and raise `after_n_builds` from
      4 to 5. Add the four `site-*` contexts to `.github/repo-standards.json`. Coverage
      covers `src/lib/**/*.ts` at 80%.
- [ ] **Step 7:** Run `scripts/check-site.sh all` and `scripts/check-base.sh all`.
      Expected: PASS.
- [ ] **Step 8:** Commit `feat(site): scaffold the results website and load its data`.

### Task 2: View models

**Files:**

- Create: `site/src/lib/format.ts`, `site/src/lib/names.ts`, `site/src/lib/view.ts`, and a
  test file beside each.

**Interfaces:**

- Consumes: `SiteData` (Task 1); `PlayerResult`, `DriverSummary`, `GameDriverResult`,
  `GpuGroupId`, `GPU_GROUPS` from `@muninn/shared`.
- Produces:
  - `type Trend = "ahead" | "behind" | "even"`; `interface Delta { text: string; trend: Trend }`
  - `formatDelta(percent: number, digits: 0 | 1): Delta`: `0.142, 1` gives `+14.2%` ahead;
    `-0.018, 1` gives `−1.8%` (U+2212) behind; anything that rounds to zero gives `0.0%`
    (or `0%`) even.
  - `formatNumber(value: number | null, digits: number): string`, `"n/a"` for null.
  - `formatUpdated(iso: string): string`, e.g. `updated 03:00 UTC`.
  - `plural(count: number, word: string): string`, e.g. `1 device`, `7 devices`.
  - `interface DriverName { label: string; short: string; releaseUrl: string | null;
repository: string | null }`
  - `driverName(driver: string, catalog: PublishedCatalog): DriverName`. `"stock"` gives
    label and short `Stock`. `"<source>@<release>"` gives label `<source name>
<release>`, short `<source name>`, the release's URL when the catalog lists that tag,
    else `https://github.com/<repository>/releases`. An unknown source gives the raw id
    as label and null links.
  - `consoleName`, `playerOf` (name and kind), `gameTitle`: the catalog's name, or the id
    when missing.
  - `groupLabel(group, catalog)`: `Thor Base, Pro, Max` from the group's model names;
    `gpuName(group, catalog)`: the first model's `gpu`, e.g. `Adreno 740`. The group id
    when no model has it.
  - `DEFAULT_GPU_GROUP = "adreno-740"`; `paths`: `home(group)` (`/` for the default
    group, else `/<group>/`), `player(group, console, player)`, `game(group, console,
player, game)`, all with trailing slashes.
  - `homeView(data, group): ConsoleSection[]` where `ConsoleSection { console; name;
players: PlayerRow[] }` and `PlayerRow { name; kind; href; line: string; delta: Delta |
null }`. Catalog order. Lines: `Use <label> · <n devices>` (then `· maintainer-tested`
    when it is), `Stock is fine here · <n devices>`, or `Needs <minDevices> devices ·
<n> so far`; delta null for `none`.
  - `playerView(data, result): PlayerView` with `readout`, `splits`, `unranked`,
    `columns`, `games`, `graphs`, `tabs`, `devices`, `updated`, `preview`, `groupLinks`.
  - `gameView(data, result, game): GameView` with `readout`, `rows` (label, devices,
    delta, best, stock, flagged, `averageFps`, `onePercentLowFps`,
    `stuttersPerMinute`), `unranked`, `preview`, `groupLinks`.
  - `groupLinks(data, group, target)`: one link per GPU group, to the same player or
    game page when the other group has that result, else to that group's home.
  - `GAMES_SHOWN = 6`.

Copy, fixed here so the tests can pin it:

- Readout title: `Use <label>`, `Stock is fine here`, or `Not ranked yet`.
- Readout sentence: `Faster than stock in all <n> games, backed by <d devices>.` or `Faster
than stock in <w> of <n> games, backed by <d devices>.`; for stock, `No driver beats
stock by <margin>% or more yet.` (`recommendMargin` as a percent); for none, `Each
driver needs <minDevices> devices before it's ranked.`
- Source line: `Get it from <owner/repo>`, linking the release.
- Flag: `Crashes or breaks <n game(s)>` on a split row; a flagged table cell reads
  `Flagged`.
- Unranked reasons: `needs <k more device(s)>`, `is built for a different GPU`, else
  `isn't ranked yet`.
- Preview title: `<player> on <gpu>: use <label> (+14.2%)`, `<player> on <gpu>: stock is
fine here`, or `<player> on <gpu>: not ranked yet`; game pages put `<game> in <player>`
  first. Description: the readout sentence.

Each split row carries `driver`, `label`, `devices`, `delta`, `best`, `stock`,
`maintainerTested`, `unverified`, `flag` and `releaseUrl`, and shows them as the spec
lists: the device count, `unverified` for typed-only data, `maintainer-tested` where it
applies, the glitch flag, and a `Release page` link.

Ordering: splits are the ranked drivers by percent, highest first, with stock as the
`reference run` at 0; gold (`best`) only on the recommended driver. Columns are the
ranked non-stock drivers in split order. Games are numbered 1 up by title. A game's best
is the ranked, unflagged driver with the highest percent above 0, else `Stock`. The
runner-up is the next ranked non-stock driver after the recommendation. The player's
device count is the largest `devices` among its drivers.

- [ ] **Step 1: Write the failing tests**, one `describe` per function, using the sample
      fixture through `loadSiteData()` plus small inline results for edge cases. Pin each
      copy line above, the ordering rules, U+2212, `n/a` for nulls, the unknown-id
      fallbacks (Review Focus 2), and `groupLinks` with and without a counterpart (Review
      Focus 4).
- [ ] **Step 2:** Run `pnpm --filter @muninn/site test`. Expected: FAIL on missing exports.
- [ ] **Step 3:** Implement the three files.
- [ ] **Step 4:** Run `scripts/check-site.sh test`. Expected: PASS at 80% or more.
- [ ] **Step 5:** Commit `feat(site): turn the dataset into page views`.

### Task 3: The delta graph's geometry

**Files:**

- Create: `site/src/lib/graph.ts`, `site/src/lib/graph.test.ts`

**Interfaces:**

- Produces:
  - `interface GraphPoint { number: number; percent: number | null; best: boolean }`
  - `interface GraphGeometry { width: number; height: number; stockY: number;
gridlines: { y: number; label: string }[]; ticks: { x: number; label: string }[];
line: string; area: string; points: { x: number; y: number; trend: "ahead" |
"behind"; best: boolean }[] }`
  - `deltaGraph(points: GraphPoint[], size: { width: number; height: number }):
GraphGeometry`. The y range runs from the lowest to the highest percent, always
    including 0, widened to whole 10% steps; gridlines every 10% labeled `+10%`, `0%`,
    `−10%`. Games sit at even x steps labeled by number. Null percents are skipped. `area`
    closes the line down to `stockY`, so the component can clip it above (green) and
    below (red).
  - `playerView`'s `graphs` (Task 2) is `{ driver, label, short, points: GraphPoint[] }[]`.

- [ ] **Step 1: Write the failing tests**: zero sits at `stockY`; a set of `+14%` and
      `−3%` gives gridlines `+20%`, `+10%`, `0%`, `−10%`; x positions are evenly spaced
      with labels `1` to `n`; all-null input gives an empty `line` and `area` and no
      points; `best` passes through.
- [ ] **Step 2:** Run the test. Expected: FAIL.
- [ ] **Step 3:** Implement `deltaGraph`.
- [ ] **Step 4:** Run `scripts/check-site.sh test`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(site): draw a driver's lead over stock game by game`.

### Task 4: The Splits Board world and the home page

**Files:**

- Create: `site/src/styles/tokens.css`, `site/src/styles/site.css`,
  `site/src/layouts/Base.astro`, `site/src/components/Delta.astro`,
  `site/src/components/TypeTag.astro`, `site/src/components/SampleTag.astro`,
  `site/src/components/GroupSwitch.astro`, `site/src/pages/[group]/index.astro`
- Modify: `site/src/pages/index.astro`

**Interfaces:**

- Consumes: `homeView`, `groupLabel`, `gpuName`, `formatUpdated`, `paths`,
  `DEFAULT_GPU_GROUP` (Task 2).
- Produces: `Base.astro` with props `{ title: string; description: string; path: string;
groupLinks: { label: string; href: string; current: boolean }[] }`; `Delta.astro` with
  `{ delta: Delta; size: "row" | "large" | "readout"; best?: boolean }`.

- [ ] **Step 1:** Load the impeccable skill and read its craft floor.
- [ ] **Step 2:** Tokens from the `DESIGN.md` front matter as CSS custom properties, dark
      by default and the `paper-*` set under `prefers-color-scheme: light`; Archivo
      (with the width axis, from the package's `wdth.css`) and Azeret Mono. `Base.astro`:
      head with title, description, canonical, `og:title`, `og:description`, `og:url`,
      `og:type`, `twitter:card` `summary`, and `theme-color` for each scheme; header with
      the wordmark, the links `Consoles`, `How scores work` and `Data`, and the GPU
      switch (links styled as a segmented control, neutral selection); footer.
- [ ] **Step 3:** The home page, per `SiteHome.dc.html`: heading `Which GPU driver should
your Thor use?`, the intro `Pick a console, then a player. Each community driver is
compared with stock in head-to-head sessions recorded on real Thors.`, the meta line
      `<gpu> · updated HH:MM UTC` with the sample tag when `sample`, then each console's
      player rows (name, type tag, line, delta; `not ranked yet` in muted when null),
      then `Have a Thor with Shizuku? Add your own results with the Muninn app.` linking
      to `https://github.com/ThePrismSystem/muninn`. With no results: `No results yet.
The first ones appear the night after someone records a session.` `/` renders the
      default group; `/[group]/` the others.
- [ ] **Step 4:** Run `pnpm --filter @muninn/site build` with the sample data, then the
      impeccable `shot` of `/` at 390px and 1280px in both themes. Fix what it shows.
- [ ] **Step 5:** Run `scripts/check-site.sh all`. Expected: PASS.
- [ ] **Step 6:** Commit `feat(site): open on the consoles and their best drivers`.

### Task 5: Player and game pages

**Files:**

- Create: `site/src/components/Readout.astro`, `SplitRow.astro`, `GameTable.astro`,
  `DeltaGraph.astro`, `GlitchFlag.astro`, `MethodNote.astro`, `Contribute.astro`;
  `site/src/pages/[group]/[console]/[player]/index.astro` and
  `site/src/pages/[group]/[console]/[player]/[game]/index.astro`

**Interfaces:**

- Consumes: `playerView`, `gameView`, `GAMES_SHOWN`, `deltaGraph` (Tasks 2 and 3);
  `Base.astro`, `Delta.astro` (Task 4).

- [ ] **Step 1:** The player page, per `SitePlayer.dc.html`: breadcrumb `Consoles /
<console> · <gpu>`, the player name with its type tag, player tabs for the console's
      other players, the readout (title, gold readout number, sentence, `Get it from`
      link, seam, runner-up), the splits list with `Splits against stock · Vulkan ·
<n devices> · updated HH:MM UTC`, the `Not ranked yet:` note, the by-game table
      (`Lead over stock in each game. The best driver for each game is in gold.`, `Swipe
the table sideways to see each driver.` under 900px, rows past `GAMES_SHOWN` behind a
      `Show all` checkbox, game names linking to game pages), the delta graph
      (`One driver, game by game`, a radio group of drivers styled as a segmented control
      switching graphs with CSS `:has()`, the recommended driver checked; caption `Games
are numbered as in the table above. Gold points are games where <short> is the best
driver.`), the method note with `Read the full method` and `Download the dataset`, and
      the contribute block (`Add your Thor's results`, `The Muninn app records sessions on
your Thor. It's free and open source.`, `Get the app on GitHub`). On a phone the
      readout comes first; from 900px it sits right of the splits.
- [ ] **Step 2:** The game page: breadcrumb to the player, the game title, the readout for
      the game's best driver, and split rows that add average FPS, 1% low and stutters
      per minute in mono.
- [ ] **Step 3:** Build with the sample data and `shot` a player and a game page at 360px,
      390px and 1280px in both themes. Fix what it shows.
- [ ] **Step 4:** Run `scripts/check-site.sh all`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(site): show each player's splits and each game's runs`.

### Task 6: Method, data and missing pages, and a build test

**Files:**

- Create: `site/src/pages/method.astro`, `site/src/pages/data.astro`,
  `site/src/pages/404.astro`, `site/test/build.test.ts`
- Modify: `site/vitest.config.ts` (include `test/**/*.test.ts`, timeout for builds),
  `site/wrangler.jsonc` (`"not_found_handling": "404-page"`)

**Interfaces:**

- Consumes: everything above. The test builds with Astro's `build()` API into a temporary
  `outDir`, once per fixture, with `MUNINN_DATA_DIR` set.

- [ ] **Step 1: Write the failing test** `build.test.ts`:
  - sample: `index.html` has the heading and every sample player's name; each result has
    a player page whose `og:title` names its readout (`use <label>`, `stock is fine
here` or `not ranked yet`) and whose canonical URL is under the configured site; each
    game in a result has a game page; `method/index.html`, `data/index.html` and
    `404.html` exist; every page has both `theme-color` metas and no `<script` tag.
  - empty (Review Focus 1): `index.html` says `No results yet.` and no player page
    exists.
- [ ] **Step 2:** Run it. Expected: FAIL on the missing method, data and 404 pages.
- [ ] **Step 3:** The method page explains the scoring in plain words from the spec's
      Scoring section: runs scored against the target frame rate, per-session ratios
      against stock, one vote per device, typed runs at half weight, a 90-day half-life,
      three devices before a driver is ranked, glitch flags, and the 3% margin, each value
      read from `dataset.config`. The data page links `/data/dataset.json`,
      `/data/runs.csv`, `/data/sessions.json` and `/data/catalog.json`, says each is
      published nightly under CC BY 4.0, and says raw frame times aren't published. The
      404 page links home.
- [ ] **Step 4:** Run `scripts/check-site.sh all`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(site): explain the method and offer the data`.

### Task 7: Publish nightly, finish and document

**Files:**

- Modify: `.github/workflows/nightly.yml`, `CLAUDE.md`,
  `docs/superpowers/specs/2026-12-10-muninn-design.md`, `.impeccable/surfaces/site.md`,
  `DESIGN.md`

- [ ] **Step 1:** Nightly: `score build` writes to `$RUNNER_TEMP/data`; a new step runs
      `pnpm --filter @muninn/site build` with `MUNINN_DATA_DIR: ${{ runner.temp }}/data`;
      the next copies the data into `site/dist/data`; publishing is unchanged. Run
      `actionlint` and `zizmor`. Expected: no findings.
- [ ] **Step 2:** Docs: CLAUDE.md gains the `site/` check row and how to build the site
      locally; the spec's Names and addresses line drops the `pages.dev` redirect and its
      Architecture line names Workers static assets; the site brief's scope says Workers
      static assets instead of Pages.
- [ ] **Step 3:** Finish review: build with the sample data, `shot` every page type at
      360px, 390px and 1280px in both themes (Review Focus 5), dispatch the
      impeccable finish reviewer against the brief's direction contract, and fix each
      material finding. Record the site-specific components (game table, graph switch,
      group switch) in `DESIGN.md`.
- [ ] **Step 4:** Run `scripts/check-site.sh all` and `scripts/check-base.sh all`.
      Expected: PASS.
- [ ] **Step 5:** Commit `ci(site): build the site with each night's dataset`.

## Amendments after the plan review

These override the task text above where they differ.

- **Split order (Task 2).** The recommended driver leads, as the spec says, even when a
  flagged driver is faster. The other ranked drivers follow by percent, highest first,
  with stock as the reference run at 0. Stock is never listed as unranked.
- **Per-game best (Tasks 2 and 5).** A game's best is the ranked, unflagged driver with
  the highest percent that beats stock by `recommendMargin` or more; otherwise `Stock`
  when some driver is ranked, and `Not ranked yet` when none is. Gold goes only on a
  driver best. The game page's readout follows the same rule.
- **Stock and none results (Tasks 2 and 5).** With no ranked non-stock drivers, the
  player page leaves out the by-game table and the graph. Otherwise the first column's
  radio is checked when the recommendation isn't a driver. The `Needs <minDevices>
devices · <n> so far` line counts the largest `devices` among custom drivers only.
- **Cells (Task 2).** A driver with no result for a game, or not ranked in it, gets a
  null delta, and the cell shows `n/a`. A test pins it (Review Focus 3).
- **Short names (Task 2).** When two columns share a source name, both use the full
  label.
- **Copy (Task 2).** With one game: `Faster than stock in its one game, backed by <d
devices>.` Unranked reasons check `forThisGpu` before devices. A game row whose
  `minorGlitchDevices` is above 0 shows `minor glitches on <n devices>` in muted text,
  never orange (spec Scoring 7: "Minor glitches show as a note").
- **Sample path (Task 1).** `SAMPLE_DATA_DIR` resolves from `process.cwd()`
  (`fixtures/sample`), never from `import.meta.url`, which points into Astro's bundle
  during a build. `MUNINN_DATA_DIR` is absolute in the nightly job.
- **Config file (Task 1).** `astro.config.ts`, included in `site/tsconfig.json`, so the
  typed ESLint project service finds it. ESLint lints the `.ts` files; `astro check`
  covers the `.astro` files.
- **Fonts (Task 4).** Fontsource registers `Archivo Variable` and `Azeret Mono Variable`.
  `tokens.css` names those families first, then the DESIGN.md fallbacks.
- **Graph types (Tasks 2 and 3).** `GraphPoint` is defined in `graph.ts` and Task 2
  imports it, so Task 3 runs before Task 2's graph code; the plan's order stands, with
  Task 2 importing the type once Task 3 lands, or both in Task 2's commit. The zero line
  is labeled `stock`.
- **Navigation (Task 5).** The breadcrumb's console links to `<home>#<console>`, and each
  console section on the home page has that id. Player tabs list only players with a
  result for the same GPU group and console.
- **Fixture (Tasks 1 and 7).** The sample has one player with 30 games and a driver
  source with a long name, for Review Focus 5.
- **Worker config (Task 6).** `not_found_handling` goes inside `assets`.
- **Spec (Task 7).** The Website approach and the Architecture line record that pages are
  static HTML with no client JavaScript: the graph is drawn at build time and switched
  with CSS.
