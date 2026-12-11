import { driverId, type Issue, type Submission } from "@muninn/shared";

import { lookup, type WorkerBundle } from "./bundle.js";

/** The panel's top refresh rate. */
const MAX_FPS = 120;
/** Present times jitter around the refresh rate, so a recorded average may run this far over. */
const RECORDED_FPS_TOLERANCE = 1.01;
const NS_PER_SECOND = 1e9;
const CAPTURE_SECONDS = 60;
/** How far the first and last frames may sit from the ends of the capture. */
const CAPTURE_SLACK_SECONDS = 1;

type Run = Submission["runs"][number];

function catalogIssues(submission: Submission, bundle: WorkerBundle): Issue[] {
  const issues: Issue[] = [];
  const issue = (path: string, message: string): void => {
    issues.push({ path, message });
  };
  if (lookup(bundle.thorModels, submission.thorModel) === undefined) {
    issue("thorModel", "isn't a Thor model in the catalog");
  }
  const games = lookup(bundle.games, submission.console);
  if (games === undefined) {
    issue("console", "isn't a console in the catalog");
  }
  const player = lookup(bundle.players, submission.player);
  if (player === undefined) {
    issue("player", "isn't a player in the catalog");
  } else if (!player.consoles.includes(submission.console)) {
    issue("player", "doesn't run this console");
  } else if (!player.vulkan) {
    issue("player", "doesn't render with Vulkan, so the driver makes no difference");
  }
  const gameIsPort = lookup(bundle.players, submission.game)?.kind === "native-port";
  if (games !== undefined && !games.includes(submission.game)) {
    issue("game", "isn't one of this console's games");
  } else if (player?.kind === "native-port" && submission.game !== submission.player) {
    issue("game", "must be the native port itself");
  } else if (player?.kind === "emulator" && gameIsPort) {
    issue("game", "is a native port, which runs on its own");
  }
  submission.runs.forEach((run, index) => {
    if (run.driver.kind === "custom") {
      if (!bundle.driverSources.includes(run.driver.source)) {
        issue(`runs.${String(index)}.driver.source`, "isn't a driver source in the catalog");
      } else if (player?.customDrivers === false) {
        issue(`runs.${String(index)}.driver`, "is a custom driver, which this player can't load");
      }
    }
  });
  return issues;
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
    }
    if (run.onePercentLowFps !== null && run.onePercentLowFps > run.averageFps) {
      issues.push({ path: `${path}.onePercentLowFps`, message: "is above the average" });
    }
  });
  return issues;
}

/** Every rule the spec sets for a session that the schema can't check, against the bundled catalog. */
export function sessionIssues(submission: Submission, bundle: WorkerBundle): Issue[] {
  return [
    ...catalogIssues(submission, bundle),
    ...runSetIssues(submission.runs),
    ...speedIssues(submission),
  ];
}
