import { GPU_GROUPS, type Catalog, type ScoringConfig } from "@muninn/shared";
import { z } from "zod";

/** What the Worker needs from the catalog and the scoring config, in lookup form. */
export const workerBundleSchema = z.strictObject({
  thorModels: z.record(z.string(), z.enum(GPU_GROUPS)),
  players: z.record(
    z.string(),
    z.strictObject({
      kind: z.enum(["emulator", "native-port"]),
      consoles: z.array(z.string()),
      vulkan: z.boolean(),
      customDrivers: z.boolean(),
    }),
  ),
  /** Each console's game ids, native ports included. */
  games: z.record(z.string(), z.array(z.string())),
  driverSources: z.array(z.string()),
  runScoreWeights: z.strictObject({ average: z.number(), onePercentLow: z.number() }),
  minDevices: z.int().positive(),
});
export type WorkerBundle = z.infer<typeof workerBundleSchema>;

/**
 * A record entry by key, never one inherited from Object.prototype: a slug such as
 * "constructor" would otherwise find a built-in.
 */
export function lookup<T>(record: Readonly<Record<string, T>>, key: string): T | undefined {
  return Object.hasOwn(record, key) ? record[key] : undefined;
}

export function workerBundle(catalog: Catalog, config: ScoringConfig): WorkerBundle {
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
          kind: player.kind,
          consoles: player.consoles,
          vulkan: player.renderers.includes("vulkan"),
          customDrivers: player.customDrivers !== null,
        },
      ]),
    ),
    games,
    driverSources: catalog.driverSources.map((source) => source.id),
    runScoreWeights: config.runScoreWeights,
    minDevices: config.minDevices,
  };
}
