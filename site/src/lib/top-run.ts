import { formatDate, formatNumber, fpsText, NBSP } from "./format.js";
import { driverName, driverSource, type DriverSource } from "./names.js";

import type { SiteData } from "./data.js";
import type { TopRun } from "@muninn/shared";

/** One setting a run was made with. */
export interface Fact {
  readonly label: string;
  readonly value: string;
}

/** A player's fastest run of one game. */
export interface TopRunView {
  readonly averageFps: string;
  /** "fps with Mr. Purple Turnip T22", which follows the number. */
  readonly unitAndDriver: string;
  readonly source: DriverSource | null;
  readonly onePercentLowFps: string;
  readonly stuttersPerMinute: string;
  readonly minorGlitches: boolean;
  readonly facts: readonly Fact[];
  /** When it was recorded, or typed in and so unverified. */
  readonly origin: string;
}

const DIGITS = 1;
const GHZ_DIGITS = 2;
const KHZ_PER_GHZ = 1_000_000;
const HZ_PER_MHZ = 1_000_000;

function clusterText(cpuMaxKhz: readonly (number | null)[]): string {
  const caps = cpuMaxKhz.map((khz) =>
    khz === null ? "unread" : (khz / KHZ_PER_GHZ).toFixed(GHZ_DIGITS),
  );
  return `${caps.join(", ")}${NBSP}GHz`;
}

function tuningFacts(tuning: NonNullable<TopRun["tuning"]>): Fact[] {
  const { profile, cpuMaxKhz, gpuMaxHz } = tuning;
  return [
    ...(profile === null ? [] : [{ label: "Clocks", value: profile }]),
    { label: "CPU caps", value: clusterText(cpuMaxKhz) },
    ...(gpuMaxHz === null
      ? []
      : [{ label: "GPU cap", value: `${String(Math.floor(gpuMaxHz / HZ_PER_MHZ))}${NBSP}MHz` }]),
  ];
}

function facts(data: SiteData, run: TopRun): Fact[] {
  const thor = data.catalog.thorModels.find((model) => model.id === run.thorModel)?.name;
  const speed = run.fanSpeedPercent === null ? "" : ` · ${String(run.fanSpeedPercent)}%`;
  return [
    { label: "Thor", value: thor ?? run.thorModel },
    ...(run.performanceMode === null
      ? []
      : [{ label: "Performance mode", value: run.performanceMode }]),
    ...(run.fanSetting === null ? [] : [{ label: "Fan", value: `${run.fanSetting}${speed}` }]),
    ...(run.tuning === null ? [] : tuningFacts(run.tuning)),
    ...(run.playerVersion === null ? [] : [{ label: "Player version", value: run.playerVersion }]),
    { label: "Target", value: fpsText(String(run.targetFps)) },
  ];
}

export function topRunView(data: SiteData, run: TopRun): TopRunView {
  const driver = driverName(run.driver, data.catalog);
  const date = formatDate(run.submittedAt);
  return {
    averageFps: formatNumber(run.averageFps, DIGITS),
    unitAndDriver: `fps with ${run.driver === "stock" ? "the stock driver" : driver.label}`,
    source: driverSource(driver),
    onePercentLowFps: formatNumber(run.onePercentLowFps, DIGITS),
    stuttersPerMinute: formatNumber(run.stuttersPerMinute, DIGITS),
    minorGlitches: run.glitches === "minor",
    facts: facts(data, run),
    origin: run.entry === "recorded" ? `Recorded ${date}` : `Typed in ${date} · unverified`,
  };
}
