import {
  CUSTOM_FAN,
  FAN_SETTINGS,
  PERFORMANCE_MODES,
  TUNER_PROFILES,
  driverId,
  publishedVersion,
  type Session,
  type TopRun,
} from "@muninn/shared";

interface Candidate {
  readonly session: Session;
  readonly driver: string;
  readonly averageFps: number;
  readonly onePercentLowFps: number | null;
  readonly stuttersPerMinute: number | null;
  readonly glitches: TopRun["glitches"];
}

function candidates(session: Session): Candidate[] {
  return session.runs.flatMap((run) => {
    const { averageFps, glitches } = run;
    if (glitches === "major" || glitches === "crashed" || averageFps === null || averageFps <= 0) {
      return [];
    }
    return [
      {
        session,
        driver: driverId(run.driver),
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

/** The value when it's one of the known ones, else null. */
function known<T extends string>(values: readonly T[], value: string): T | null {
  return values.find((candidate) => candidate === value) ?? null;
}

function tuningOf(session: Session): TopRun["tuning"] {
  const { clocks } = session;
  // Without a tuning app the caps are Android's, which move with heat.
  if (!clocks?.tuner) {
    return null;
  }
  return {
    profile: known(TUNER_PROFILES, clocks.tuner.profile),
    cpuMaxKhz: [...clocks.cpu]
      .sort((left, right) => left.firstCore - right.firstCore)
      .map((cap) => cap.maxKhz),
    gpuMaxHz: clocks.gpu?.maxHz ?? null,
  };
}

/** The fastest run that finished without major glitches, with the settings its session used. */
export function topRun(sessions: readonly Session[]): TopRun | null {
  const best = sessions.flatMap((session) => candidates(session)).sort(better)[0];
  if (best === undefined) {
    return null;
  }
  const { session, ...run } = best;
  const version = publishedVersion.safeParse(session.playerVersion);
  const fanSetting = known(FAN_SETTINGS, session.fanSetting);
  return {
    ...run,
    entry: session.entry,
    submittedAt: session.submittedAt,
    thorModel: session.thorModel,
    targetFps: session.targetFps,
    playerVersion: version.success ? version.data : null,
    performanceMode: known(PERFORMANCE_MODES, session.performanceMode),
    fanSetting,
    fanSpeedPercent: fanSetting === CUSTOM_FAN ? (session.fanSpeedPercent ?? null) : null,
    tuning: tuningOf(session),
  };
}
