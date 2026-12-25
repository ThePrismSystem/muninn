import {
  OTHER_PLAYER,
  driverId,
  type Catalog,
  type DriverRef,
  type GpuGroupId,
  type Issue,
  type RequestedApp,
  type RunScoreWeights,
  type ScoringConfig,
  type Submission,
} from "@muninn/shared";

interface RulePlayer {
  readonly consoles: readonly string[];
  readonly vulkan: boolean;
  readonly customDrivers: boolean;
}

/** What the session rules and the hold check need from the catalog and config, by id. */
export interface RuleCatalog {
  readonly thorModels: Readonly<Record<string, GpuGroupId>>;
  readonly players: Readonly<Record<string, RulePlayer>>;
  /** The player that has each Android package. */
  readonly packages: Readonly<Record<string, string>>;
  /** Each console's game ids. */
  readonly games: Readonly<Record<string, readonly string[]>>;
  readonly driverSources: readonly string[];
  /** Each driver source's published release tags. */
  readonly releases: Readonly<Record<string, readonly string[]>>;
  readonly runScoreWeights: RunScoreWeights;
  readonly minDevices: number;
}

/**
 * A record entry by key, never one inherited from Object.prototype: a slug such as
 * "constructor" would otherwise find a built-in.
 */
export function lookup<T>(record: Readonly<Record<string, T>>, key: string): T | undefined {
  return Object.hasOwn(record, key) ? record[key] : undefined;
}

export function ruleCatalog(
  catalog: Catalog,
  config: ScoringConfig,
  releases: Readonly<Record<string, readonly { readonly tag: string }[]>>,
): RuleCatalog {
  const games: Record<string, string[]> = {};
  for (const game of catalog.games) {
    (games[game.console] ??= []).push(game.id);
  }
  return {
    thorModels: Object.fromEntries(catalog.thorModels.map((model) => [model.id, model.gpuGroup])),
    players: Object.fromEntries(
      catalog.players.map((player) => [
        player.id,
        {
          consoles: player.consoles,
          vulkan: player.renderers.includes("vulkan"),
          customDrivers: player.customDrivers !== null,
        },
      ]),
    ),
    packages: Object.fromEntries(
      catalog.players.flatMap((player) => player.packages.map((name) => [name, player.id])),
    ),
    games,
    driverSources: catalog.driverSources.map((source) => source.id),
    releases: Object.fromEntries(
      Object.entries(releases).map(([source, list]) => [
        source,
        list.map((release) => release.tag),
      ]),
    ),
    runScoreWeights: config.runScoreWeights,
    minDevices: config.minDevices,
  };
}

/** The panel's top refresh rate. */
const MAX_FPS = 120;
/** The slowest typed average a running run may have; slower ones are crashes, typed as 0. */
const MIN_TYPED_FPS = 1;
/** Present times jitter around the refresh rate, so a recorded average may run this far over. */
const RECORDED_FPS_TOLERANCE = 1.01;
const NS_PER_SECOND = 1e9;
const CAPTURE_SECONDS = 60;
/** How far the first and last frames may sit from the ends of the capture. */
const CAPTURE_SLACK_SECONDS = 1;

type Run = Submission["runs"][number];

/** What names a session's player and must suit it; a sent and a stored session both have it. */
interface Identity {
  readonly player: string;
  readonly console: string;
  app?: RequestedApp | null | undefined;
  readonly runs: readonly { readonly driver: DriverRef }[];
}

/** Either proves the app loads drivers through libadrenotools; the other two only help it. */
const LOADING_LIBRARIES = ["libhook_impl.so", "libmain_hook.so"] as const;

function appIssues(app: RequestedApp | null | undefined): Issue[] {
  if (!app) {
    return [{ path: "app", message: "is needed for an app the catalog lacks" }];
  }
  return LOADING_LIBRARIES.some((name) => app.libraries.includes(name))
    ? []
    : [{ path: "app.libraries", message: `need ${LOADING_LIBRARIES.join(" or ")}` }];
}

/** Whether the session's player is one the catalog has, runs its console and loads its drivers. */
function playerIssues(session: Identity, rules: RuleCatalog): Issue[] {
  if (session.player === OTHER_PLAYER) {
    return appIssues(session.app);
  }
  const issues: Issue[] = [];
  const player = lookup(rules.players, session.player);
  if (player === undefined) {
    issues.push({ path: "player", message: "isn't a player in the catalog" });
  } else if (!player.consoles.includes(session.console)) {
    issues.push({ path: "player", message: "doesn't run this console" });
  } else if (!player.vulkan) {
    issues.push({
      path: "player",
      message: "doesn't render with Vulkan, so the driver makes no difference",
    });
  }
  if (session.app) {
    issues.push({ path: "app", message: "is only for an app the catalog lacks" });
  }
  session.runs.forEach((run, index) => {
    if (run.driver.kind === "custom" && player?.customDrivers === false) {
      issues.push({
        path: `runs.${String(index)}.driver`,
        message: "is a custom driver, which this player can't load",
      });
    }
  });
  return issues;
}

/** The session under the catalog player `id`, without the app it named. */
function asPlayer<T extends Identity>(session: T, id: string): T {
  const named = { ...session, player: id };
  delete named.app;
  return named;
}

/**
 * A session in an app the catalog lacked when it was recorded, as the player that has the
 * app's package now, with whatever keeps it from being that player's. Null while no player
 * has the package.
 */
export function claimed<T extends Identity>(
  session: T,
  rules: RuleCatalog,
): { readonly session: T; readonly issues: readonly Issue[] } | null {
  const id =
    session.player === OTHER_PLAYER && session.app
      ? lookup(rules.packages, session.app.package)
      : undefined;
  if (id === undefined) {
    return null;
  }
  const named = asPlayer(session, id);
  return { session: named, issues: playerIssues(named, rules) };
}

/** The session under the player that has its app now, or as it is when none does or it doesn't suit. */
export function identified<T extends Identity>(session: T, rules: RuleCatalog): T {
  const claim = claimed(session, rules);
  return claim?.issues.length === 0 ? claim.session : session;
}

function catalogIssues(submission: Submission, rules: RuleCatalog): Issue[] {
  const issues: Issue[] = [];
  const issue = (path: string, message: string): void => {
    issues.push({ path, message });
  };
  if (lookup(rules.thorModels, submission.thorModel) === undefined) {
    issue("thorModel", "isn't a Thor model in the catalog");
  }
  const games = lookup(rules.games, submission.console);
  if (games === undefined) {
    issue("console", "isn't a console in the catalog");
  }
  if (games !== undefined && !games.includes(submission.game)) {
    issue("game", "isn't one of this console's games");
  }
  submission.runs.forEach(({ driver }, index) => {
    if (driver.kind === "stock") {
      return;
    }
    if (!rules.driverSources.includes(driver.source)) {
      issue(`runs.${String(index)}.driver.source`, "isn't a driver source in the catalog");
    } else if (!(lookup(rules.releases, driver.source) ?? []).includes(driver.release)) {
      issue(`runs.${String(index)}.driver.release`, "isn't a release this source has published");
    }
  });
  return [...issues, ...playerIssues(submission, rules)];
}

function runSetIssues(runs: readonly Run[]): Issue[] {
  const issues: Issue[] = [];
  if (new Set(runs.map((run) => driverId(run.driver))).size < 2) {
    issues.push({ path: "runs", message: "need at least two different drivers" });
  }
  const orders = new Set(runs.map((run) => run.order));
  if (orders.size !== runs.length || runs.some((run) => run.order >= runs.length)) {
    issues.push({ path: "runs", message: "need orders 0 to n - 1, each once" });
  }
  return issues;
}

function recordedIssue(frameTimesNs: readonly number[]): string | null {
  const first = frameTimesNs[0];
  const last = frameTimesNs.at(-1);
  if (first === undefined || last === undefined || frameTimesNs.length < 2) {
    return "need frames across the capture unless the run crashed";
  }
  if (frameTimesNs.some((time, index) => index > 0 && time <= (frameTimesNs[index - 1] ?? time))) {
    return "must only go forward";
  }
  if (
    first > CAPTURE_SLACK_SECONDS * NS_PER_SECOND ||
    last < (CAPTURE_SECONDS - CAPTURE_SLACK_SECONDS) * NS_PER_SECOND ||
    last > (CAPTURE_SECONDS + CAPTURE_SLACK_SECONDS) * NS_PER_SECOND
  ) {
    return `must cover the ${String(CAPTURE_SECONDS)}-second capture`;
  }
  const fps = ((frameTimesNs.length - 1) * NS_PER_SECOND) / (last - first);
  return fps > MAX_FPS * RECORDED_FPS_TOLERANCE
    ? `average ${fps.toFixed(1)} FPS, above the panel's ${String(MAX_FPS)} Hz`
    : null;
}

function speedIssues(submission: Submission): Issue[] {
  const issues: Issue[] = [];
  if (submission.entry === "recorded") {
    submission.runs.forEach((run, index) => {
      const problem = run.glitches === "crashed" ? null : recordedIssue(run.frameTimesNs);
      if (problem !== null) {
        issues.push({ path: `runs.${String(index)}.frameTimesNs`, message: problem });
      }
    });
    return issues;
  }
  submission.runs.forEach((run, index) => {
    const path = `runs.${String(index)}`;
    if (run.averageFps > MAX_FPS) {
      issues.push({
        path: `${path}.averageFps`,
        message: `is above the panel's ${String(MAX_FPS)} Hz`,
      });
    } else if (run.averageFps === 0 && run.glitches !== "crashed") {
      issues.push({
        path: `${path}.averageFps`,
        message: "is 0, so the run must be marked crashed",
      });
    } else if (run.averageFps > 0 && run.averageFps < MIN_TYPED_FPS) {
      issues.push({
        path: `${path}.averageFps`,
        message: `is under ${String(MIN_TYPED_FPS)} FPS; mark a run that slow crashed, with 0`,
      });
    }
    if (run.onePercentLowFps !== null && run.onePercentLowFps > run.averageFps) {
      issues.push({ path: `${path}.onePercentLowFps`, message: "is above the average" });
    }
  });
  return issues;
}

/** Every rule the spec sets for a session that the schema can't check, against the catalog. */
export function sessionIssues(submission: Submission, rules: RuleCatalog): Issue[] {
  return [
    ...catalogIssues(submission, rules),
    ...runSetIssues(submission.runs),
    ...speedIssues(submission),
  ];
}
