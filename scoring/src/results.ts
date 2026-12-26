import {
  GPU_GROUP_FAMILY,
  driverIdParts,
  scoreRuns,
  sessionPairs,
  standing,
  type DeviceKey,
  type Standing,
} from "@muninn/shared";

import { aggregatePairs, median, sessionWeight, type DeviceObservation } from "./aggregate.js";
import { fitAgainstStock } from "./fit.js";
import { devicePseudonym } from "./public-session.js";
import { topRun } from "./top-run.js";

import type {
  Catalog,
  DriverSummary,
  GameDriverResult,
  GpuGroupId,
  PlayerResult,
  Recommendation,
  RunExport,
  ScoredRun,
  ScoringConfig,
  Session,
} from "@muninn/shared";

const STOCK = "stock";

/** A session that counts, with its GPU group, scored runs and weight. */
interface Counted {
  readonly session: Session;
  readonly gpuGroup: GpuGroupId;
  readonly runs: readonly ScoredRun[];
  readonly weight: number;
}

/** A game result with the log score kept for the summary: the trusted fit's when ranked. */
interface GameResult {
  readonly game: string;
  readonly result: GameDriverResult;
  readonly logScore: number | null;
  readonly devices: ReadonlySet<DeviceKey>;
  readonly models: ReadonlySet<string>;
}

function countedSessions(runExport: RunExport, catalog: Catalog, config: ScoringConfig): Counted[] {
  const hidden = new Set(runExport.hiddenDevices);
  const groupOf = new Map(catalog.thorModels.map((model) => [model.id, model.gpuGroup]));
  const asOf = new Date(runExport.exportedAt);
  return runExport.sessions.flatMap((session) => {
    const gpuGroup = groupOf.get(session.thorModel);
    if (session.status !== "accepted" || hidden.has(session.deviceKey) || gpuGroup === undefined) {
      return [];
    }
    return [
      {
        session,
        gpuGroup,
        runs: scoreRuns(session, config.runScoreWeights),
        weight: sessionWeight(session.entry, new Date(session.submittedAt), asOf, config),
      },
    ];
  });
}

export function groupBy<T>(items: readonly T[], keyOf: (item: T) => string): Map<string, T[]> {
  const groups = new Map<string, T[]>();
  for (const item of items) {
    const key = keyOf(item);
    groups.set(key, [...(groups.get(key) ?? []), item]);
  }
  return groups;
}

function medianOrNull(values: readonly (number | null)[]): number | null {
  const present = values.filter((value): value is number => value !== null);
  return present.length === 0 ? null : median(present);
}

/** The median across devices of each device's median, so a busy device gets one vote. */
function deviceMedian(
  sessions: readonly Counted[],
  driver: string,
  pick: (run: ScoredRun) => number | null,
): number | null {
  const byDevice = groupBy(sessions, (counted) => counted.session.deviceKey);
  return medianOrNull(
    [...byDevice.values()].map((deviceSessions) =>
      medianOrNull(
        deviceSessions.flatMap((counted) =>
          counted.runs.filter((run) => run.driver === driver && run.score !== null).map(pick),
        ),
      ),
    ),
  );
}

function sortDrivers<T extends Standing & { readonly driver: string }>(drivers: readonly T[]): T[] {
  return [...drivers].sort((left, right) => {
    if (left.ranked !== right.ranked) {
      return left.ranked ? -1 : 1;
    }
    const byPercent = left.ranked && right.ranked ? right.percent - left.percent : 0;
    return byPercent === 0 ? left.driver.localeCompare(right.driver) : byPercent;
  });
}

class PlayerScorer {
  private readonly maintainers: ReadonlySet<string>;

  constructor(
    private readonly catalog: Catalog,
    private readonly config: ScoringConfig,
    private readonly gpuGroup: GpuGroupId,
  ) {
    this.maintainers = new Set(config.maintainerDevices);
  }

  /** The config names the maintainer's devices by pseudonym, since it's public. */
  private isMaintainer(deviceKey: DeviceKey): boolean {
    return this.maintainers.has(devicePseudonym(deviceKey));
  }

  forThisGpu(driver: string): boolean {
    const parts = driverIdParts(driver);
    if (parts === null) {
      return true;
    }
    const entry = this.catalog.driverSources.find((candidate) => candidate.id === parts.source);
    return entry?.gpuFamilies.includes(GPU_GROUP_FAMILY[this.gpuGroup]) ?? false;
  }

  game(game: string, sessions: readonly Counted[]): GameResult[] {
    const observations: DeviceObservation[] = sessions.flatMap((counted) =>
      sessionPairs(counted.runs).map((pair) => ({
        ...pair,
        gpuGroup: this.gpuGroup,
        console: counted.session.console,
        player: counted.session.player,
        game,
        device: counted.session.deviceKey,
        weight: counted.weight,
      })),
    );
    const medians = aggregatePairs(observations);
    const allScores = fitAgainstStock(medians);
    const trustedScores = fitAgainstStock(
      medians.filter(
        (pair) =>
          pair.devices >= this.config.minDevices ||
          pair.deviceKeys.some((key) => this.isMaintainer(key)),
      ),
    );
    const drivers = new Set(sessions.flatMap((counted) => counted.runs.map((run) => run.driver)));
    return [...drivers].map((driver) =>
      this.gameDriver(
        game,
        driver,
        sessions,
        allScores.get(driver) ?? null,
        // Stock is the reference: its score is 0 whenever anything links to it.
        (driver === STOCK ? allScores : trustedScores).get(driver) ?? null,
      ),
    );
  }

  private gameDriver(
    game: string,
    driver: string,
    sessions: readonly Counted[],
    allLogScore: number | null,
    trustedLogScore: number | null,
  ): GameResult {
    const withDriver = sessions.filter((counted) =>
      counted.runs.some((run) => run.driver === driver),
    );
    const devices = new Set(withDriver.map((counted) => counted.session.deviceKey));
    const models = new Set(withDriver.map((counted) => counted.session.thorModel));
    const reporting = (answers: readonly string[]): Set<DeviceKey> =>
      new Set(
        withDriver
          .filter((counted) =>
            counted.runs.some((run) => run.driver === driver && answers.includes(run.glitches)),
          )
          .map((counted) => counted.session.deviceKey),
      );
    const broken = reporting(["major", "crashed"]);
    const maintainerTested = [...devices].some((key) => this.isMaintainer(key));
    const forThisGpu = this.forThisGpu(driver);
    const enoughData = devices.size >= this.config.minDevices || maintainerTested;
    const ranked = forThisGpu && enoughData && trustedLogScore !== null;
    const logScore = ranked ? trustedLogScore : allLogScore;
    const percent = logScore === null ? null : Math.exp(logScore) - 1;
    return {
      game,
      logScore,
      devices,
      models,
      result: {
        driver,
        ...standing(ranked, percent),
        forThisGpu,
        devices: devices.size,
        models: [...models].sort(),
        maintainerTested,
        unverified: withDriver.every((counted) => counted.session.entry === "typed"),
        flagged:
          broken.size >= this.config.glitchFlagDevices ||
          [...broken].some((key) => this.isMaintainer(key)),
        minorGlitchDevices: reporting(["minor"]).size,
        averageFps: deviceMedian(withDriver, driver, (run) => run.averageFps),
        onePercentLowFps: deviceMedian(withDriver, driver, (run) => run.onePercentLowFps),
        stuttersPerMinute: deviceMedian(withDriver, driver, (run) => run.stuttersPerMinute),
      },
    };
  }

  summary(driver: string, games: readonly GameResult[]): DriverSummary {
    const ranked = games.flatMap((game) =>
      game.result.ranked && game.logScore !== null ? [game.logScore] : [],
    );
    const meanLog =
      ranked.length === 0 ? null : ranked.reduce((sum, value) => sum + value, 0) / ranked.length;
    const forThisGpu = this.forThisGpu(driver);
    return {
      driver,
      ...standing(forThisGpu && ranked.length > 0, meanLog === null ? null : Math.exp(meanLog) - 1),
      forThisGpu,
      devices: new Set(games.flatMap((game) => [...game.devices])).size,
      models: [...new Set(games.flatMap((game) => [...game.models]))].sort(),
      maintainerTested: games.some((game) => game.result.maintainerTested),
      unverified: games.every((game) => game.result.unverified),
      games: ranked.length,
      flaggedGames: games
        .filter((game) => game.result.flagged)
        .map((game) => game.game)
        .sort(),
    };
  }

  recommend(summaries: readonly DriverSummary[]): Recommendation {
    const best = sortDrivers(
      summaries.filter(
        (summary) =>
          summary.ranked &&
          summary.driver !== STOCK &&
          summary.flaggedGames.length === 0 &&
          summary.percent >= this.config.recommendMargin,
      ),
    )[0];
    if (best !== undefined) {
      return { kind: "driver", driver: best.driver };
    }
    return summaries.some((summary) => summary.ranked && summary.driver !== STOCK)
      ? { kind: "stock" }
      : { kind: "none" };
  }
}

/**
 * Ranks every driver against stock for each GPU group, console, player and game, flags
 * drivers reported broken, and picks the recommended driver for each player.
 */
export function buildResults(
  runExport: RunExport,
  catalog: Catalog,
  config: ScoringConfig,
): PlayerResult[] {
  const players = groupBy(countedSessions(runExport, catalog, config), (counted) =>
    JSON.stringify([counted.gpuGroup, counted.session.console, counted.session.player]),
  );
  return [...players.values()]
    .flatMap((sessions) => {
      const first = sessions[0];
      if (first === undefined) {
        return [];
      }
      const scorer = new PlayerScorer(catalog, config, first.gpuGroup);
      const games = [...groupBy(sessions, (counted) => counted.session.game).entries()]
        .sort(([left], [right]) => left.localeCompare(right))
        .map(([game, gameSessions]) => {
          const results = scorer.game(game, gameSessions);
          const ranked = new Set(
            results.filter((entry) => entry.result.ranked).map((entry) => entry.result.driver),
          );
          return {
            game,
            results,
            topRun: topRun(
              gameSessions.map((counted) => counted.session),
              ranked,
            ),
          };
        });
      const byDriver = groupBy(
        games.flatMap((entry) => entry.results),
        (result) => result.result.driver,
      );
      const summaries = sortDrivers(
        [...byDriver.entries()].map(([driver, results]) => scorer.summary(driver, results)),
      );
      const recommendation = scorer.recommend(summaries);
      const leader = recommendation.kind === "driver" ? recommendation.driver : null;
      return [
        {
          gpuGroup: first.gpuGroup,
          console: first.session.console,
          player: first.session.player,
          recommendation,
          drivers: [
            ...summaries.filter((summary) => summary.driver === leader),
            ...summaries.filter((summary) => summary.driver !== leader),
          ],
          games: games.map((entry) => ({
            game: entry.game,
            drivers: sortDrivers(entry.results.map((result) => result.result)),
            topRun: entry.topRun,
          })),
        },
      ];
    })
    .sort((left, right) =>
      [left.gpuGroup, left.console, left.player]
        .join("/")
        .localeCompare([right.gpuGroup, right.console, right.player].join("/")),
    );
}

/**
 * The accepted, visible sessions on each Thor model the catalog doesn't list, which the
 * scores leave out. The hourly check refuses an unknown model, so these are sessions on a
 * model the catalog has since dropped.
 */
export function droppedModels(
  runExport: RunExport,
  catalog: Catalog,
): { thorModel: string; sessions: number }[] {
  const hidden = new Set(runExport.hiddenDevices);
  const listed = new Set(catalog.thorModels.map((model) => model.id));
  const counts = new Map<string, number>();
  for (const session of runExport.sessions) {
    if (
      session.status === "accepted" &&
      !hidden.has(session.deviceKey) &&
      !listed.has(session.thorModel)
    ) {
      counts.set(session.thorModel, (counts.get(session.thorModel) ?? 0) + 1);
    }
  }
  return [...counts.entries()]
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([thorModel, sessions]) => ({ thorModel, sessions }));
}
