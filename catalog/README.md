# Catalog

The consoles, players, driver sources, Thor models and games Muninn knows about. Each file
is checked against the schemas in `shared/src/catalog/` on every pull request, and
the nightly job publishes the catalog with the dataset.

## Adding something

Open a pull request that edits one of these files:

| File                   | Holds                                                                                                                                    |
| ---------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| `consoles.json`        | Consoles, by id and name                                                                                                                 |
| `players.json`         | Emulators and native ports: the consoles they run, their Android package names, their renderers, and the steps to switch drivers in them |
| `driver-sources.json`  | GitHub repositories that publish drivers, and the GPU families each one targets                                                          |
| `thor-models.json`     | Thor models and the GPU group each one belongs to                                                                                        |
| `games/<console>.json` | One console's game titles, and where the list came from                                                                                  |

A player lists every console it runs. Dolphin, for example, goes under both GameCube
and Wii. 3decker-NX is an exception: it also plays GameCube, Wii, Wii U and 3DS games, but
its driver steps cover just Switch and Switch 2, so it lists those two. A frontend such as
RetroArch lists only the consoles whose cores render with Vulkan, since Muninn compares
Vulkan drivers. A player only goes in once its own project page confirms which consoles it
runs. The driver steps name the player version they were written for, so stale steps
are easy to spot.

Each games file is a title list for one console, named after the console's id. The
`games` command writes it, one game per line, from one of four sources:

- A No-Intro DAT, for consoles No-Intro covers, such as the 3DS. Download the DAT from
  DAT-o-MATIC and keep it outside the repository. The command keeps one title per game
  and leaves out betas, demos and BIOS files. With a parent/clone DAT it also merges
  regional names into the USA one.
- A Redump DAT, for the disc consoles: the three PlayStations, the PSP, GameCube, Wii,
  Xbox and Xbox 360. Download it from `http://redump.org/datfile/<system>/` and keep it
  outside the repository. The command keeps the entries in Redump's Games category, so
  demos, service discs and soundtracks stay out. Redump DATs carry no parent/clone data,
  so a game renamed between regions is listed once under each name.
- A GameTDB database, for the Switch, since No-Intro has no Switch DAT. The command keeps
  each English title once and leaves out demos and tools.
- IGDB, for the Switch 2, Wii U, DS and Vita, which no DAT the command reads covers.
  Pass the IGDB platform id: 508, 41, 20 or 46. The command keeps games with a dated
  release on that platform and leaves out DLC, bundles and updates. It reads
  `IGDB_CLIENT_ID` and `IGDB_CLIENT_SECRET` from its environment; a Twitch developer
  application gives you both. Keep them in the repository root's `.env`, which git
  ignores. They never go into the app, the site or CI.

```sh
pnpm --filter @muninn/scoring score games --dat <file> --source "No-Intro: <DAT name and date>" --out "$PWD/catalog/games/3ds.json"
pnpm --filter @muninn/scoring score games --dat <file> --source "Redump: <DAT name> (<date>)" --out "$PWD/catalog/games/ps2.json"
pnpm --filter @muninn/scoring score games --gametdb <file> --source "GameTDB: SwitchTDB (<version>)" --out "$PWD/catalog/games/switch.json"
(cd scoring && ./node_modules/.bin/tsx --env-file=../.env src/cli.ts games --igdb 508 --source "IGDB: Nintendo Switch 2 (<date>)" --out "$PWD/../catalog/games/switch-2.json")
```

Pass absolute paths, since the command runs from `scoring/`. A native port picks from
its console's games, the same as an emulator.

The catalog holds names and links only. Never add driver files, game files, ROMs, BIOS
files or keys.

## Not catalogued yet

GameNative and DroidDeck run PC games, so they wait for a PC games list.
