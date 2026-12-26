import { randomUUID } from "node:crypto";

import { deviceKey, driverIdParts, toRecord, type DeviceKey } from "@muninn/shared";

import type {
  Catalog,
  GlitchAnswer,
  MeasuredRun,
  RunExport,
  ScoringConfig,
  Session,
  Submission,
} from "@muninn/shared";

const NS_PER_SECOND = 1e9;
const HEX = 16;
const DEVICE_KEY_LENGTH = 64;
const CAPTURE_SECONDS = 60;
export const EXPORTED_AT = "2026-12-10T03:00:00.000Z";
const SUBMITTED_AT = "2026-12-01T10:00:00.000Z";

/** A distinct, valid device key for each number. */
export function device(number: number): DeviceKey {
  return deviceKey.parse(number.toString(HEX).padStart(DEVICE_KEY_LENGTH, "0"));
}

export const testConfig: ScoringConfig = {
  runScoreWeights: { average: 0.5, onePercentLow: 0.5 },
  recordedWeight: 1,
  typedWeight: 0.5,
  halfLifeDays: 90,
  minDevices: 3,
  glitchFlagDevices: 2,
  recommendMargin: 0.03,
  maintainerDevices: [],
};

export function testCatalog(): Catalog {
  return {
    consoles: [{ id: "switch", name: "Nintendo Switch" }],
    players: [
      {
        id: "eden-duo",
        name: "Eden Duo",
        kind: "emulator",
        consoles: ["switch"],
        packages: ["dev.eden.duo"],
        renderers: ["vulkan"],
        customDrivers: { steps: ["Open Settings, then GPU driver."], writtenFor: "1.4.1" },
      },
    ],
    driverSources: [
      {
        id: "purple-turnip",
        name: "Mr. Purple Turnip",
        repository: "MrPurple666/purple-turnip",
        gpuFamilies: ["adreno-6xx", "adreno-7xx", "adreno-8xx"],
        packageRules: [],
      },
      {
        id: "k11mch1",
        name: "K11MCH1",
        repository: "K11MCH1/AdrenoToolsDrivers",
        gpuFamilies: ["adreno-6xx", "adreno-7xx", "adreno-8xx"],
        packageRules: [],
      },
      {
        id: "whitebelyash-turnip-ci",
        name: "whitebelyash Turnip CI",
        repository: "whitebelyash/AdrenoToolsDrivers",
        gpuFamilies: ["adreno-8xx"],
        packageRules: [],
      },
    ],
    thorModels: [
      {
        id: "thor-pro",
        name: "Thor Pro",
        soc: "Snapdragon 8 Gen 2",
        gpu: "Adreno 740",
        gpuGroup: "adreno-740",
        ramGb: 12,
      },
      {
        id: "thor-max",
        name: "Thor Max",
        soc: "Snapdragon 8 Gen 2",
        gpu: "Adreno 740",
        gpuGroup: "adreno-740",
        ramGb: 16,
      },
    ],
    games: [],
  };
}

/** One run: the driver id ("stock" or "source@release") and its average frame rate. */
export interface RunSpec {
  readonly driver: string;
  readonly fps: number;
  readonly glitches?: GlitchAnswer;
}

export interface SessionSpec {
  readonly device: DeviceKey;
  readonly runs: readonly RunSpec[];
  readonly game?: string;
  readonly status?: Session["status"];
  readonly thorModel?: string;
}

function driverRef(driver: string): Session["runs"][number]["driver"] {
  const parts = driverIdParts(driver);
  return parts === null
    ? { kind: "stock", version: "744.12" }
    : { kind: "custom", source: parts.source, release: parts.release };
}

function sessionFields(spec: SessionSpec) {
  return {
    id: randomUUID(),
    deviceKey: spec.device,
    signedAt: SUBMITTED_AT,
    submittedAt: SUBMITTED_AT,
    status: spec.status ?? "accepted",
    thorModel: spec.thorModel ?? "thor-pro",
    gpu: "Adreno (TM) 740",
    androidBuild: "AYN-Thor-13-20240101",
    console: "switch",
    player: "eden-duo",
    playerVersion: "1.4.1",
    renderer: "vulkan",
    game: spec.game ?? "alpha-quest",
    targetFps: 60,
    performanceMode: "Performance",
    fanSetting: "Smart",
  } as const;
}

function runFields(run: RunSpec, order: number) {
  return {
    driver: driverRef(run.driver),
    order,
    startTempC: 38,
    endTempC: 40,
    glitches: run.glitches ?? "none",
  };
}

/** A typed session; with no 1% low, a run's score is its frame rate over 60. */
export function typedSession(spec: SessionSpec): Session {
  return {
    ...sessionFields(spec),
    entry: "typed",
    runs: spec.runs.map((run, order) => ({
      ...runFields(run, order),
      averageFps: run.fps,
      onePercentLowFps: null,
      stuttersPerMinute: null,
    })),
  };
}

/** A recorded session measured from a steady 60-second capture at each run's frame rate. */
export function recordedSession(spec: SessionSpec): Session {
  const { submittedAt, status, ...fields } = sessionFields(spec);
  const submission: Submission = {
    ...fields,
    entry: "recorded",
    runs: spec.runs.map((run, order) => {
      const frames = run.fps === 0 ? 0 : Math.round(run.fps * CAPTURE_SECONDS) + 1;
      const step = NS_PER_SECOND / run.fps;
      return {
        ...runFields(run, order),
        frameTimesNs: Array.from({ length: frames }, (_, index) => Math.round(index * step)),
      };
    }),
  };
  return { ...toRecord(submission), submittedAt, status };
}

/** What a test may change in a session built here: anything but its entry and runs. */
export type SessionChanges = Partial<Omit<Session, "entry" | "runs">>;

/** The session with `change` applied to each run, kept typed or recorded as it was. */
export function changeRuns(
  session: Session,
  change: (run: MeasuredRun) => Partial<Pick<MeasuredRun, "driver" | "onePercentLowFps">>,
): Session {
  // The branches match, but each keeps its own kind of run.
  return session.entry === "typed"
    ? { ...session, runs: session.runs.map((run) => ({ ...run, ...change(run) })) }
    : { ...session, runs: session.runs.map((run) => ({ ...run, ...change(run) })) };
}

export function runExport(
  sessions: readonly Session[],
  hiddenDevices: readonly DeviceKey[] = [],
): RunExport {
  return { exportedAt: EXPORTED_AT, sessions: [...sessions], hiddenDevices: [...hiddenDevices] };
}

const REQUEST_FPS = 10;

/** A held session in an app the catalog lacked, stock at 10 fps against purple-turnip at `fps`. */
export function heldRequest(
  number: number,
  packageName: string,
  change: SessionChanges = {},
  fps = REQUEST_FPS,
): Session {
  return {
    ...typedSession({
      device: device(number),
      status: "held",
      runs: [
        { driver: "stock", fps: REQUEST_FPS },
        { driver: "purple-turnip@v25.1.0", fps },
      ],
    }),
    player: "other",
    app: { package: packageName, name: "Vita Next", libraries: ["libhook_impl.so"] },
    ...change,
  };
}
