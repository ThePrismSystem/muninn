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
and Wii. A player only goes in once its own project page confirms which consoles it
runs. The driver steps name the player version they were written for, so stale steps
are easy to spot.

Each games file is a title list for one console, named after the console's id. A console
with a No-Intro DAT gets its list from that DAT: download the parent/clone XML from
DAT-o-MATIC, keep it outside the repository, and run

```sh
pnpm --filter @muninn/scoring score games --dat <file> --source "No-Intro: <DAT name and date>" --out "$PWD/catalog/games/<console>.json"
```

That keeps one title per game, in its USA name when there is one, and leaves out
betas, demos and BIOS files. No-Intro has no Switch DAT, so Switch titles are added by
hand in pull requests. A native port needs no entry: it shows up as a game of its own,
under its player's name.

The catalog holds names and links only. Never add driver files, game files, ROMs, BIOS
files or keys.

## Not catalogued yet

These players are planned and need their consoles, packages and driver steps
confirmed: Cemu, NetherSX2, Azahar RF, Asterwake, Banana Native, Pocket Native,
GameNative, DroidDeck, hakuX, PPSSPP Duo, Vita3K+, WatermelonDS, Xendroid+, aPS3e,
ARMSX2, ARMSX3, DuckStation, ARMSX1, Dolphin and RetroArch.
