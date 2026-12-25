import { driverId, type Session, type TopRun } from "@muninn/shared";

import { publicSession, type PublicClocks } from "./public-session.js";

interface Candidate {
  readonly session: Session;
  readonly driver: string;
  readonly averageFps: number;
  readonly onePercentLowFps: number | null;
  readonly stuttersPerMinute: number | null;
  readonly glitches: TopRun["glitches"];
}

function candidates(session: Session, drivers: ReadonlySet<string>): Candidate[] {
  return session.runs.flatMap((run) => {
    const { averageFps, glitches } = run;
    const driver = driverId(run.driver);
    if (
      !drivers.has(driver) ||
      glitches === "major" ||
      glitches === "crashed" ||
      averageFps === null ||
      averageFps <= 0
    ) {
      return [];
    }
    return [
      {
        session,
        driver,
        averageFps,
        onePercentLowFps: run.onePercentLowFps,
        stuttersPerMinute: run.stuttersPerMinute,
        glitches,
      },
    ];
  });
}

/** Recorded runs first, then the fastest, the higher 1% low, the newer session and the lower id. */
function better(left: Candidate, right: Candidate): number {
  const recorded = (run: Candidate) => (run.session.entry === "recorded" ? 1 : 0);
  return (
    recorded(right) - recorded(left) ||
    right.averageFps - left.averageFps ||
    (right.onePercentLowFps ?? -1) - (left.onePercentLowFps ?? -1) ||
    Date.parse(right.session.submittedAt) - Date.parse(left.session.submittedAt) ||
    (left.session.id < right.session.id ? -1 : 1)
  );
}

function tuningOf(clocks: PublicClocks | null): TopRun["tuning"] {
  // Without a tuning app the caps are Android's, which move with heat.
  if (!clocks?.tuner) {
    return null;
  }
  return {
    profile: clocks.tuner.profile,
    cpuMaxKhz: [...clocks.cpu]
      .sort((left, right) => left.firstCore - right.firstCore)
      .map((cap) => cap.maxKhz),
    gpuMaxHz: clocks.gpu?.maxHz ?? null,
  };
}

/**
 * The fastest run of one of drivers that finished without major glitches, with the settings
 * its session used. Pass only the drivers ranked for the game, so no lone device sets it.
 */
export function topRun(sessions: readonly Session[], drivers: ReadonlySet<string>): TopRun | null {
  const best = sessions.flatMap((session) => candidates(session, drivers)).sort(better)[0];
  if (best === undefined) {
    return null;
  }
  const { session, ...run } = best;
  const shown = publicSession(session);
  return {
    ...run,
    entry: shown.entry,
    submittedAt: shown.submittedAt,
    thorModel: shown.thorModel,
    targetFps: shown.targetFps,
    playerVersion: shown.playerVersion,
    performanceMode: shown.performanceMode,
    fanSetting: shown.fanSetting,
    fanSpeedPercent: shown.fanSpeedPercent,
    tuning: tuningOf(shown.clocks),
  };
}
