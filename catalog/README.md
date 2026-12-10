# Catalog

The consoles, players, driver sources and Thor models Muninn knows about. Each file
is checked against the schemas in `shared/src/catalog/` on every pull request, and
the nightly job publishes the catalog with the dataset.

## Adding something

Open a pull request that edits one of these files:

| File                  | Holds                                                                                                                                    |
| --------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| `consoles.json`       | Consoles, by id and name                                                                                                                 |
| `players.json`        | Emulators and native ports: the consoles they run, their Android package names, their renderers, and the steps to switch drivers in them |
| `driver-sources.json` | GitHub repositories that publish drivers, and the GPU families each one targets                                                          |
| `thor-models.json`    | Thor models and the GPU group each one belongs to                                                                                        |

A player lists every console it runs. Dolphin, for example, goes under both GameCube
and Wii. A player only goes in once its own project page confirms which consoles it
runs. The driver steps name the player version they were written for, so stale steps
are easy to spot.

The catalog holds names and links only. Never add driver files, games, ROMs, BIOS files
or keys.

## Not catalogued yet

These players are planned and need their consoles, packages and driver steps
confirmed: Cemu, NetherSX2, Azahar RF, Asterwake, Banana Native, Pocket Native,
GameNative, DroidDeck, hakuX, PPSSPP Duo, Vita3K+, WatermelonDS, Xendroid+, aPS3e,
ARMSX2, ARMSX3, DuckStation, ARMSX1, Dolphin and RetroArch.
