# Muninn scoring and dataset implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn an export of stored sessions into the published dataset: scored results
for every GPU group, console, player and game, the raw runs as JSON and CSV, and a
catalog that includes discovered driver releases and the games lists.

**Architecture:** A new workspace package, `scoring`, holds the scoring steps as pure
functions, one file per step, and a small CLI that reads files and writes the dataset.
`shared` gains the stored session schema (what the Worker will export from D1), the
dataset schema (what the site and app will read) and games in the catalog.

**Tech Stack:** TypeScript, Zod 4, Vitest, tsx for the CLI; GitHub's REST API for
releases; No-Intro DATs (Logiqx XML) for console game titles.

**Spec:** `docs/superpowers/specs/2026-12-10-muninn-design.md` (Scoring, What people see,
Architecture)

**Where this plan sits.** Plan 2 of six. The nightly GitHub Action that exports D1, runs
`build` and publishes to R2 lands in plan 3, which creates the Worker, D1 and the R2
bucket; until then there's nothing to export or publish to. Everything that turns an
export into the dataset is built and tested here.

## Global Constraints

- TypeScript follows the template's config: strict, `noUncheckedIndexedAccess`, no
  `eslint-disable` comments, no `as any`, no `as unknown as`.
- Each part's tests fail under 80% of lines and upload to Codecov under the part's own
  flag (`scoring` here). Codecov's patch target is 90%.
- Every CI job is a required check listed in `.github/repo-standards.json`. Workflows
  start with `permissions: {}`, pin actions to full SHAs, check out with
  `persist-credentials: false`.
- Commits are signed, Conventional Commits, and reach `main` through a pull request.
- Never commit driver binaries, game files, ROMs, BIOS files or keys. Games lists hold
  titles only.
- Never publish a raw device ID. Published data identifies a device only by a pseudonym
  derived from its device key.
- Hidden data is left out of scoring and the dataset. Held sessions stay out until
  approved.
- The dataset is published under CC BY 4.0 (`"CC-BY-4.0"`); the code is MIT.
- Spec values, all in `scoring/config.json`: run score weights 0.5 and 0.5, recorded
  weight 1, typed weight 0.5, half-life 90 days, three devices for a result, two devices
  (or the maintainer) for a glitch flag, recommendation margin 3%. A stutter is a frame
  that takes more than twice the target frame time.
- All prose follows the humanizer rules: plain sentences, no em or en dashes.
- New dependencies use the latest stable release at least 7 days old.

## Review Focus

- Drivers that were only ever compared with each other, never with stock or with a
  driver linked to stock: no score at all, not 0% and not NaN. Test in Task 4.
- A crashed run (zero FPS or a capture cut short): left out of the speed comparison, so
  no infinite log ratio, while still counting toward device counts and glitch flags.
  Tests in Tasks 2 and 5.
- One device submitting many sessions for a combination: still one vote. Test in Task 3.
- A release built for another GPU, such as an 8xx-only driver on the Adreno 740 group:
  listed, never ranked or recommended. Test in Task 5.
- A driver repository that is missing or rate-limited during discovery: the command
  fails and names the repository, so no catalog goes out with releases silently
  missing. Test in Task 6.

---

### Task 1: The `scoring` package, its checks, and run metrics

**Files:**

- Create: `scoring/package.json` (`@muninn/scoring`, private, `type: module`; scripts
  `lint`, `typecheck`, `test`, `test:unit`, `test:coverage`, `spell` as in `shared`, plus
  `score: "tsx src/cli.ts"`; dependencies `@muninn/shared: workspace:*`, `zod`; dev
  dependency `tsx`), `scoring/tsconfig.json`, `scoring/vitest.config.ts` (copies of
  `shared`'s), `scoring/src/metrics.ts`, `scripts/check-scoring.sh`,
  `.github/workflows/scoring.yml` (`shared.yml` with `shared` replaced by `scoring`,
  Codecov flag `scoring`, file `scoring/coverage/lcov.info`)
- Modify: `pnpm-workspace.yaml` (add `scoring`), `knip.json` (workspace `scoring`:
  entry `src/cli.ts`, project `src/**/*.ts`), `codecov.yml` (flag `scoring` on
  `scoring/**`, `after_n_builds: 3` in both places), `.github/repo-standards.json`
  (`scoring-lint`, `scoring-typecheck`, `scoring-test`, `scoring-quality`), `CLAUDE.md`
  (layout row status and the checks table)
- Test: `scoring/src/metrics.test.ts`

**Interfaces:**

- Produces:

```ts
export interface RecordedMetrics {
  readonly averageFps: number;
  readonly onePercentLowFps: number;
  readonly stutters: number;
  readonly durationS: number;
}
/** Null when there are fewer than two distinct frame times. */
export function recordedMetrics(
  frameTimesNs: readonly number[],
  targetFps: number,
): RecordedMetrics | null;
```

Definitions (the spec leaves the method to the builder):

- Intervals are the gaps between consecutive frame times. Zero-length gaps (repeated
  timestamps) are dropped, so a repeated frame counts once.
- `durationS` = (last − first) / 1e9. `averageFps` = interval count / `durationS`.
- `onePercentLowFps` is weighted by time: sort intervals longest first, add their
  lengths until the sum reaches 1% of the span, and return 1e9 divided by the interval
  that reaches it. This equals slicing the capture into fixed time slices, giving each
  slice the rate of the frame it falls in, and taking the 1st percentile. Do the sums in
  integer nanoseconds.
- `stutters` counts intervals longer than 2 × 1e9 / `targetFps`.

- [ ] **Step 1: Create the package and its check plumbing.** `check-scoring.sh` is
      `check-shared.sh` with `scoring` and the same four steps. Run `pnpm install`.

- [ ] **Step 2: Write the failing tests** in `metrics.test.ts`, building frame times from
      lists of interval lengths:
  - `steadyCaptureHasNoStutters`: 3600 intervals of 16_666_667 ns, target 60:
    `averageFps` ≈ 60 (2 decimals), `onePercentLowFps` ≈ 60, `stutters` 0,
    `durationS` ≈ 60.
  - `weightsTheOnePercentLowByTime`: 990 intervals of 10_000_000 ns then one of
    100_000_000 ns, target 60: `durationS` 10, `averageFps` ≈ 99.1, `onePercentLowFps`
    ≈ 10 (a frame-count 1% low would give 19), `stutters` 1.
  - `dropsRepeatedTimestamps`: times `[0, 10e6, 10e6, 20e6]` give `averageFps` 100.
  - `returnsNullForTooFewFrames`: `[]`, `[5]` and `[5, 5]` give null.

- [ ] **Step 3: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL, module not
      found.

- [ ] **Step 4: Implement `recordedMetrics`.**

- [ ] **Step 5: Run** `scripts/check-scoring.sh all`. Expected: every step passes,
      coverage at or above 80%.

- [ ] **Step 6: Commit** `feat(scoring): add the scoring package and run metrics`.

### Task 2: The stored session schema, run scores and session pairs

**Files:**

- Create: `shared/src/runs/schema.ts`, `scoring/src/score.ts`, `scoring/src/pairs.ts`
- Modify: `shared/src/index.ts` (exports)
- Test: `shared/src/runs/schema.test.ts`, `scoring/src/score.test.ts`,
  `scoring/src/pairs.test.ts`

**Interfaces:**

- Produces, from `@muninn/shared`. This is the shape the Worker stores and exports
  (plan 3); "What a run stores" in the spec, plus moderation status:

```ts
export const GLITCH_ANSWERS: readonly ["none", "minor", "major", "crashed"];
export const SESSION_STATUSES: readonly ["accepted", "held", "hidden"];
export const driverRefSchema; // discriminated on kind:
//   { kind: "stock", version: string (min 1) }
//   { kind: "custom", source: slug, release: string (min 1) }
export const sessionSchema; // discriminated on entry: "recorded" | "typed"
export const runExportSchema; // { exportedAt: ISO datetime, sessions: Session[], hiddenDevices: deviceKey[] }
export type GlitchAnswer, DriverRef, Session, RecordedSession, TypedSession, RunExport;
export function driverId(ref: DriverRef): string; // "stock" or "<source>@<release>"
```

Session fields (strict objects): `id` UUID, `deviceKey` `^[0-9a-f]{64}$`, `submittedAt`
ISO datetime, `status`, `entry`, `thorModel` slug, `gpu`, `androidBuild`, `console`
slug, `player` slug, `playerVersion`, `renderer` `"vulkan"`, `game` slug, `targetFps`
positive and at most 120, `performanceMode`, `fanSetting`, `runs` (min 2). Every run has
`driver`, `order` (integer ≥ 0), `startTempC`, `endTempC`, `glitches`. A recorded run
adds `frameTimesNs` (non-negative integers, nanoseconds from capture start); a typed run
adds `averageFps` (≥ 0) and `onePercentLowFps` (≥ 0 or null). The entry mode belongs to
the session because typed entry is its own flow.

- Produces, from `scoring`:

```ts
export interface RunScoreWeights {
  readonly average: number;
  readonly onePercentLow: number;
}
/** Each part divided by the target and capped at 1, then a weighted harmonic mean.
 *  With no 1% low, the capped average alone. 0 when either part is 0. */
export function runScore(
  averageFps: number,
  onePercentLowFps: number | null,
  targetFps: number,
  weights: RunScoreWeights,
): number;

export interface ScoredRun {
  readonly driver: string; // driverId
  readonly glitches: GlitchAnswer;
  readonly averageFps: number | null;
  readonly onePercentLowFps: number | null;
  readonly stuttersPerMinute: number | null; // recorded runs only
  readonly score: number | null; // null when crashed, unmeasurable or 0
}
/** In a typed session where any run lacks a 1% low, every run is scored on its average
 *  alone, so the runs of one session are always scored the same way. */
export function scoreRuns(session: Session, weights: RunScoreWeights): ScoredRun[];

export interface PairObservation {
  readonly a: string;
  readonly b: string;
  readonly logRatio: number;
}
/** For each pair of distinct scored drivers, a < b by string order,
 *  logRatio = ln(score a) − ln(score b). A driver run twice uses its mean log score. */
export function sessionPairs(runs: readonly ScoredRun[]): PairObservation[];
```

- [ ] **Step 1: Write the failing tests.**
  - Schema: a valid recorded and a valid typed session parse; a typed run carrying
    `frameTimesNs`, a misspelled key, `renderer: "opengl"`, a one-run session and a
    `targetFps` of 144 each fail; `driverId` gives `"stock"` and
    `"purple-turnip@v25.1.0"`.
  - `runScore`: (60, 30, 60, 0.5/0.5) ≈ 0.6667; (120, 120, 60) = 1; (45, null, 60) =
    0.75; (60, 0, 60) = 0.
  - `scoreRuns`: a run answered `crashed` has score null; a recorded run with too few
    frames has score null and null metrics; a typed run has null `stuttersPerMinute`.
  - `sessionPairs`: three scored drivers give three pairs ordered `a < b`, with
    `logRatio` = ln(sa / sb); a crashed driver appears in no pair; a driver run twice
    contributes its mean log score.

- [ ] **Step 2: Run** `pnpm --filter @muninn/shared test` and
      `pnpm --filter @muninn/scoring test`. Expected: FAIL, missing exports.

- [ ] **Step 3: Implement the schema, `runScore`, `scoreRuns` and `sessionPairs`.**

- [ ] **Step 4: Run** `scripts/check-shared.sh all` and `scripts/check-scoring.sh all`.
      Expected: both pass.

- [ ] **Step 5: Commit** `feat(scoring): score runs and compare drivers within a session`.

### Task 3: The scoring config and the cross-device medians

**Files:**

- Create: `shared/src/dataset/config.ts`, `scoring/config.json`,
  `scoring/src/aggregate.ts`
- Modify: `shared/src/index.ts`
- Test: `scoring/src/aggregate.test.ts`

**Interfaces:**

- Produces, from `@muninn/shared` (published inside the dataset, so readers can check
  the numbers):

```ts
export const scoringConfigSchema; // strict:
// { runScoreWeights: { average, onePercentLow } (positive), recordedWeight, typedWeight,
//   halfLifeDays (positive), minDevices (int ≥ 1), glitchFlagDevices (int ≥ 1),
//   recommendMargin (≥ 0), maintainerDevices: deviceKey[] }
export type ScoringConfig;
```

`scoring/config.json` holds the spec values from Global Constraints, with
`maintainerDevices: []` until plan 3 registers the maintainer's Thor.

- Produces, from `scoring`:

```ts
export function median(values: readonly number[]): number; // mean of the middle two when even; throws on empty
/** Sorted by value, the first value whose cumulative weight reaches half the total;
 *  when it lands exactly on half, the mean of that value and the next. */
export function weightedMedian(items: readonly { value: number; weight: number }[]): number;
/** recordedWeight or typedWeight, halved every halfLifeDays of age at asOf; age under 0 counts as 0. */
export function sessionWeight(
  entry: "recorded" | "typed",
  submittedAt: Date,
  asOf: Date,
  config: ScoringConfig,
): number;

export interface ComboKey {
  readonly gpuGroup: GpuGroupId;
  readonly console: string;
  readonly player: string;
  readonly game: string;
}
export interface DeviceObservation extends ComboKey, PairObservation {
  readonly device: string;
  readonly weight: number;
}
export interface PairMedian extends ComboKey, PairObservation {
  readonly weight: number;
  readonly devices: number;
  readonly deviceKeys: readonly string[];
}
/** Per combo and pair: each device's median log ratio and mean weight, then the
 *  weighted median across devices. weight is the sum of device weights. */
export function aggregatePairs(observations: readonly DeviceObservation[]): PairMedian[];
```

- [ ] **Step 1: Write the failing tests.**
  - `median([3, 1, 2])` = 2; `median([1, 2, 3, 4])` = 2.5; `median([])` throws.
  - `weightedMedian`: (1,1),(2,1),(3,1) → 2; (1,1),(3,1) → 2; (1,3),(10,1) → 1.
  - `sessionWeight`: recorded at 90 days → 0.5; typed today → 0.5; typed at 180 days →
    0.125; dated a day in the future → 1.
  - `oneDeviceOneVote`: device A with 20 sessions at log ratio 0.5 and devices B and C
    with one each at −0.1, all weight 1 → `logRatio` −0.1, `devices` 3, `weight` 3.
  - Observations for two games stay in two results.
  - `scoring/config.json` parses with `scoringConfigSchema`.

- [ ] **Step 2: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run** both check scripts with `all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(scoring): combine devices with one vote each`.

### Task 4: Scores against stock

**Files:**

- Create: `scoring/src/fit.ts`
- Test: `scoring/src/fit.test.ts`

**Interfaces:**

- Produces:

```ts
export interface PairEdge {
  readonly a: string;
  readonly b: string;
  readonly logRatio: number;
  readonly weight: number;
}
/** Weighted least squares for each driver's log score with stock fixed at 0:
 *  minimizes Σ weight · (x[a] − x[b] − logRatio)². Only drivers connected to stock
 *  through the edges get a value. Empty when no edge touches stock. */
export function fitAgainstStock(edges: readonly PairEdge[]): Map<string, number>;
```

Find stock's connected component by breadth-first search, build the normal equations
for its other drivers, and solve them with Gaussian elimination and partial pivoting.
The system is small (one row per driver tested on a game).

- [ ] **Step 1: Write the failing tests.**
  - One edge `x` vs stock at ln 1.2 → `x` ≈ ln 1.2, stock 0.
  - A chain: `x` vs stock ln 1.1, `y` vs `x` ln 1.2 → `y` ≈ ln 1.1 + ln 1.2.
  - Disagreeing triangle, all weight 1: `x` vs stock 0.1, `y` vs stock 0.3, `y` vs `x` 0.1 →
    `x` ≈ 0.1333, `y` ≈ 0.2667 (4 decimals).
  - Weight matters: `x` vs stock 0.1 at weight 3 and `x` vs stock 0.5 at weight 1 → `x` ≈ 0.2.
  - `neverComparedWithStock`: edges `z` vs `w` only → empty map; with an added `x` vs stock
    edge → map has stock and `x`, not `z` or `w`.

- [ ] **Step 2: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement `fitAgainstStock`.**

- [ ] **Step 4: Run** `scripts/check-scoring.sh all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(scoring): score drivers against stock`.

### Task 5: Results, glitch flags and the recommendation

**Files:**

- Create: `shared/src/dataset/schema.ts`, `scoring/src/results.ts`
- Modify: `shared/src/catalog/schema.ts` (`GPU_GROUP_FAMILY`), `shared/src/index.ts`
- Test: `scoring/src/results.test.ts`

**Interfaces:**

- Consumes: Tasks 2 to 4.
- Produces, from `@muninn/shared`:

```ts
export const GPU_GROUP_FAMILY: { readonly "adreno-740": "adreno-7xx"; readonly "adreno-650": "adreno-6xx" };
export const datasetSchema; // strict, numbers finite:
// { formatVersion: 1, generatedAt: ISO datetime, license: "CC-BY-4.0", config: ScoringConfig,
//   results: PlayerResult[] }
// PlayerResult: { gpuGroup, console, player, recommendation, drivers: DriverSummary[],
//   games: { game: string, drivers: GameDriverResult[] }[] }
// recommendation: { kind: "driver", driver: string } | { kind: "stock" } | { kind: "none" }
// GameDriverResult: { driver, percent: number | null, ranked, forThisGpu, devices, models: string[],
//   maintainerTested, unverified, flagged, minorGlitchDevices,
//   averageFps, onePercentLowFps, stuttersPerMinute (number | null) }
// DriverSummary: { driver, percent: number | null, ranked, forThisGpu, devices, models,
//   maintainerTested, unverified, games: number, flaggedGames: string[] }
export type Dataset, PlayerResult, GameDriverResult, DriverSummary, Recommendation;
```

- Produces, from `scoring`:

```ts
export function buildResults(
  runExport: RunExport,
  catalog: Catalog,
  config: ScoringConfig,
): PlayerResult[];
```

Rules, in the spec's terms:

- Only `accepted` sessions from devices not in `hiddenDevices` count. A session whose
  `thorModel` isn't in the catalog is skipped. The GPU group comes from the Thor model.
- A combination is (GPU group, console, player, game). `percent` is
  exp(fitted log score) − 1, or null when the driver isn't connected to stock. Two fits
  run per game: one over every pair median, and a trusted one over the pair medians that
  at least `minDevices` devices, or a maintainer device, reported. A ranked driver's
  `percent` comes from the trusted fit, so a comparison only one or two devices made
  never sets a ranked score; an unranked driver shows the full fit's value.
- For a driver in a game: `devices` counts devices with a session that ran it, crashed
  runs included; `models` lists their Thor models; `maintainerTested` when any is in
  `maintainerDevices`; `unverified` when all of them were typed; `flagged` when at least
  `glitchFlagDevices` devices, or any maintainer device, answered `major` or `crashed`;
  `minorGlitchDevices` counts devices that answered `minor`. The three speed figures are
  medians of each device's median over its scored runs, so a busy device gets one vote
  (stutters from recorded runs only), null when none.
- `forThisGpu` is true for stock and for a custom driver whose source lists the group's
  family. A source missing from the catalog counts as not for this GPU.
- Enough data: `devices` ≥ `minDevices`, or `maintainerTested`. `ranked` = `forThisGpu`
  and enough data and a score in the trusted fit.
- A summary's `percent` is exp(mean log score) − 1 over the games where the driver is
  ranked (the geometric mean of its per-game ratios); `games` counts them; `ranked`
  when `games` ≥ 1. `flaggedGames` lists every game where it's flagged.
- Recommendation: among ranked custom drivers with no flagged game and `percent` ≥
  `recommendMargin`, the highest `percent` (ties by driver id). Otherwise `stock` when a
  custom driver is ranked, else `none`, since nothing is known yet about the drivers
  that could beat stock. A flag in any game rules a driver out, even a game
  short of three devices, so a driver that breaks a game isn't recommended.
- The recommended driver leads a player's summaries. Otherwise drivers sort ranked first
  by `percent` descending, then the rest by driver id.
  Results sort by GPU group, console, player; games by id.

- [ ] **Step 1: Write the failing tests**, with a small catalog and sessions built by
      helpers in the test file:
  - Three devices put `purple-turnip@v1` 10% ahead of stock on one game → ranked,
    `percent` ≈ 0.10, recommendation `{ kind: "driver", driver: "purple-turnip@v1" }`.
  - Two devices only → listed, not ranked, recommendation `none`.
  - The same two devices, one of them the maintainer's → ranked and `maintainerTested`.
  - A driver 2% ahead with three devices → recommendation `stock`.
  - `anotherGpusDriver`: an 8xx-only source three devices measured 30% ahead on the
    Adreno 740 group → `forThisGpu` false, not ranked, not recommended.
  - `crashedRunsCountButDontCompare`: two devices answer `crashed` for a driver → it's
    `flagged`, its `devices` count includes them, no NaN appears, and it isn't recommended
    though it's fastest elsewhere.
  - One maintainer `major` answer flags the driver.
  - Held and hidden sessions, and a hidden device's sessions, change nothing.
  - Typed-only data → `unverified`.
  - The general `percent` over two ranked games at +10% and +21% ≈ 0.1544
    (sqrt(1.1 × 1.21) − 1).
  - The output parses with `datasetSchema` once wrapped in a dataset.

- [ ] **Step 2: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement `GPU_GROUP_FAMILY`, the dataset schema and `buildResults`.**

- [ ] **Step 4: Run** both check scripts with `all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(scoring): rank drivers and recommend one per player`.

### Task 6: Driver release discovery

**Files:**

- Create: `scoring/src/releases.ts`
- Modify: `shared/src/catalog/schema.ts` (`releaseSchema`), `shared/src/index.ts`
- Test: `scoring/src/releases.test.ts`

**Interfaces:**

- Produces, from `@muninn/shared`:

```ts
export const releaseSchema; // strict { tag, name, publishedAt: ISO datetime, prerelease: boolean, url }
export type Release;
```

- Produces, from `scoring`:

```ts
export interface HttpResponse {
  readonly ok: boolean;
  readonly status: number;
  json(): Promise<unknown>;
}
export type Fetcher = (
  url: string,
  init: { headers: Record<string, string> },
) => Promise<HttpResponse>;
/** One request per source: GET https://api.github.com/repos/<repository>/releases?per_page=100.
 *  Drafts and unpublished releases are dropped; name falls back to the tag.
 *  Newest first. Throws naming the repository on a network failure, a non-OK response,
 *  or a body that isn't the expected JSON. */
export function discoverReleases(
  sources: readonly DriverSource[],
  fetcher: Fetcher,
  token?: string,
): Promise<Record<string, Release[]>>;
```

Headers: `Accept: application/vnd.github+json`, `X-GitHub-Api-Version: 2022-11-28`,
`User-Agent: muninn-scoring`, and `Authorization: Bearer <token>` when a token is given.
The body is checked with a Zod schema of the fields used (`tag_name`, `name`,
`published_at`, `draft`, `prerelease`, `html_url`).

- [ ] **Step 1: Write the failing tests** with a fake fetcher:
  - Two sources map to their releases, newest first; a draft and a release with
    `published_at: null` are dropped; a null `name` becomes the tag.
  - The token goes into `Authorization` only when given.
  - `missingRepositoryNamesIt`: a 404 for one source rejects with a message containing
    `K11MCH1/AdrenoToolsDrivers` and `404`; a 403 (rate limit) the same.
  - A body that isn't an array rejects, naming the repository.

- [ ] **Step 2: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run** both check scripts with `all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(scoring): discover driver releases on GitHub`.

### Task 7: Games in the catalog and the games-list builder

**Files:**

- Create: `scoring/src/games.ts`, `catalog/games/switch.json`
- Modify: `shared/src/catalog/schema.ts`, `shared/src/catalog/validate.ts`,
  `shared/src/catalog/load.ts`, `shared/src/index.ts`, `catalog/README.md`
- Test: `shared/src/catalog/validate.test.ts`, `shared/src/catalog/load.test.ts`,
  `scoring/src/games.test.ts`

**Interfaces:**

- Produces, from `@muninn/shared`:

```ts
export const gameSchema; // strict { id: slug, title: non-empty }
export const gamesFileSchema; // strict { source: non-empty, games: Game[] }
// rawCatalogSchema gains games: record of console id → GamesFile, default {}.
export interface CatalogGame { readonly id: string; readonly title: string; readonly console: string; readonly nativePort: boolean }
// Catalog becomes the raw catalog with games: CatalogGame[].
export type Game, GamesFile;
```

- `loadCatalog` reads `catalog/games/<console>.json` for each file present; the folder
  may be missing. A file's issues use `games/<console>.json` as the path.
- `validateCatalog` adds `unknown console "<id>"` for a games file whose console isn't
  listed and `duplicate id "<id>"` for a repeated game id within a console. Each
  native-port player becomes a game on each of its consoles, with the player's id and
  name and `nativePort: true` ("A native port is its own game entry"); a listed game
  with the same id is a duplicate.
- `catalog/games/switch.json`: `{ "source": "Curated by pull request", "games": [] }`.
  No-Intro has no Switch DAT, so Switch titles are added by pull request like players.

- Produces, from `scoring`:

```ts
export interface DatEntry {
  readonly name: string;
  readonly cloneOf: string | null;
}
/** Reads <game> and <machine> entries (name and cloneof attributes) from a Logiqx XML DAT. */
export function parseDat(xml: string): DatEntry[];
/** One title per parent/clone group, preferring USA, then World, Europe, Japan, then any.
 *  Drops [BIOS] entries and any with a (Beta…), (Proto…), (Demo), (Sample), (Kiosk),
 *  (Pirate), (Debug), (Program), (Update) or (DLC) tag. Titles have every (…) and […]
 *  group removed. Sorted and unique. */
export function oneGameOneRom(entries: readonly DatEntry[]): string[];
export function slugify(title: string): string; // NFKD, accents dropped, & → and, other runs → "-"; "game" if empty
export function gamesFile(titles: readonly string[], source: string): GamesFile; // repeated slugs get -2, -3
```

Entities in attribute values (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`, `&#N;`) are
decoded. A No-Intro parent/clone DAT groups regional names through `cloneof`; entries
without it group by their title.

- [ ] **Step 1: Write the failing tests.**
  - Catalog: a games file for an unknown console, a repeated game id, and a listed game
    that collides with a native port each give their message; `peanuts-native` appears
    as a Switch game with `nativePort: true`; `loadCatalog` on the real `catalog/` folder
    still loads; a malformed games file names `games/switch.json`.
  - DAT: a synthetic DAT with `Alpha Quest (USA)`, its clones `Alpha Quest (Japan)` and
    `Arufa Kuesuto (Japan)`, `Beta Racer (Europe) (Beta)`, `Cats &amp; Dogs (World)`,
    `Delta Force (Japan)`, `[BIOS] Nintendo 3DS (World)`, `Echo (Europe) (Demo)`,
    `Foxtrot (Europe) (Rev 1)` and `Foxtrot (USA)` gives
    `["Alpha Quest", "Cats & Dogs", "Delta Force", "Foxtrot"]`.
  - `slugify("Cats & Dogs")` = `cats-and-dogs`, `slugify("Pokémon X")` = `pokemon-x`,
    `slugify("ドラえもん")` = `game`; two titles with the same slug give `x` and `x-2`.

- [ ] **Step 2: Run** `pnpm --filter @muninn/shared test` and
      `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement**, update `catalog/README.md` with how games are added.

- [ ] **Step 4: Run** both check scripts with `all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(catalog): add games lists and build them from DATs`.

### Task 8: Publishing the dataset

**Files:**

- Create: `scoring/src/publish.ts`, `scoring/src/cli.ts`
- Modify: `shared/src/catalog/schema.ts` (`publishedCatalogSchema`),
  `shared/src/index.ts`, `CLAUDE.md`, `README.md`
- Test: `scoring/src/publish.test.ts`, `scoring/src/cli.test.ts`

**Interfaces:**

- Consumes: everything above.
- Produces, from `@muninn/shared`:

```ts
export const publishedCatalogSchema; // strict { generatedAt, consoles, players, driverSources,
//   thorModels, games: CatalogGame[], releases: record of source id → Release[] }
```

- Produces, from `scoring`:

```ts
/** sha256 of the device key, first 16 hex characters. */
export function devicePseudonym(deviceKey: string): string;
/** Accepted sessions from visible devices, with deviceKey replaced by device. */
export function publishedSessions(runExport: RunExport): PublishedSession[];
/** RFC 4180, one row per run of each published session, header first. A text cell that
 *  starts with =, +, - or @ gets a leading ' so spreadsheets don't run it as a formula. */
export function runsCsv(runExport: RunExport, catalog: Catalog, config: ScoringConfig): string;
export interface CliDeps {
  readonly fetcher: Fetcher;
  readonly env: Readonly<Record<string, string | undefined>>;
  readonly now: () => Date;
  readonly stdout: (line: string) => void;
  readonly stderr: (line: string) => void;
}
/** Returns the exit code: 0 done, 1 failed (message on stderr), 2 usage. */
export function main(argv: readonly string[], deps: CliDeps): Promise<number>;
```

CSV columns: `session,device,submitted_at,entry,thor_model,gpu_group,console,player,player_version,game,driver,target_fps,glitches,average_fps,one_percent_low_fps,stutters_per_minute,run_score`.

CLI commands (run as `pnpm --filter @muninn/scoring score <command> …`):

- `releases --catalog <dir> --out <file>`: writes discovered releases, using
  `GITHUB_TOKEN` from the environment when set.
- `build --export <file> --catalog <dir> --config <file> --releases <file> --out <dir>`:
  writes `dataset.json`, `sessions.json`, `runs.csv` and `catalog.json`. The dataset and
  catalog are checked against their schemas before anything is written.
- `games --dat <file> --source <text> --out <file>`: writes a games file.

`cli.ts` ends with the entry call guarded by `import.meta.url` matching `process.argv[1]`,
so tests import `main` without running it.

- [ ] **Step 1: Write the failing tests.**
  - `devicePseudonym` is 16 lowercase hex characters, stable, and differs from the key.
  - `publishedSessions` drops held, hidden and hidden-device sessions and never contains a
    device key (search the JSON for each key).
  - `runsCsv` quotes a `playerVersion` of `1.4.1, hotfix` and a value with a quote.
  - `cli.test.ts`, in a temp folder with a fixture export of three devices: `build` exits
    0 and writes four files; `dataset.json` parses with `datasetSchema` and recommends the
    driver the fixture favors; `catalog.json` parses with `publishedCatalogSchema`;
    `releases` with a fake fetcher writes the releases; `games` writes a games file; an
    unknown command exits 2; a missing export file exits 1 naming it.

- [ ] **Step 2: Run** `pnpm --filter @muninn/scoring test`. Expected: FAIL.

- [ ] **Step 3: Implement `publish.ts` and `cli.ts`.** Update `CLAUDE.md` (scoring's row
      and checks) and `README.md` (Status), humanized.

- [ ] **Step 4: Run** both check scripts and `scripts/check-base.sh all`. Expected: pass.

- [ ] **Step 5: Commit** `feat(scoring): publish the dataset from an export`.

### Task 9: The 3DS games list and the pull request

**Files:**

- Create: `catalog/games/3ds.json`

- [ ] **Step 1: Get the No-Intro DAT** for "Nintendo - Nintendo 3DS (Decrypted)" in
      parent/clone XML from DAT-o-MATIC (`datomatic.no-intro.org`). Keep it outside the
      repo. If the site needs a person to download it, ask the maintainer.

- [ ] **Step 2: Build the list**:
      `pnpm --filter @muninn/scoring score games --dat <file> --source "No-Intro: <DAT name and version>" --out "$PWD/catalog/games/3ds.json"`.
      Expected: a few hundred to a few thousand titles; spot-check that regional names
      collapsed and no demos or betas remain.

- [ ] **Step 3: Run** `scripts/check-shared.sh test` (the real catalog loads) and
      `scripts/check-base.sh typos`. Expected: pass; allow game titles in typos by
      excluding `catalog/games/`.

- [ ] **Step 4: Commit** `feat(catalog): add the 3DS games list from No-Intro`.

- [ ] **Step 5: Open the pull request** with `/openpr`. When it's merged, run
      `~/git/new-repo-templating/apply-settings.sh ThePrismSystem/muninn` so the scoring
      jobs become required.
