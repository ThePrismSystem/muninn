# Muninn

[![codecov](https://codecov.io/gh/ThePrismSystem/muninn/graph/badge.svg?token=JGMOOFD1QY)](https://codecov.io/gh/ThePrismSystem/muninn)

The AYN Thor can load about eight community GPU drivers, but nobody publishes numbers
on which one works best in which emulator or native port. Muninn collects head-to-head
driver comparisons from Thor owners, scores each driver against the stock driver, and
shows which one to use for each player and game.

It's an Android app that records comparisons and shows results, plus a read-only
website with the same results.

## Status

Being built plan by plan. The catalog, the scoring that turns driver comparisons into
rankings, and the API that takes signed sessions are built. The Android app is a
skeleton so far, and the website and recording in the app come next. The design is in
[docs/superpowers/specs/2026-12-10-muninn-design.md](docs/superpowers/specs/2026-12-10-muninn-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## Layout

| Folder     | What                                                                |
| ---------- | ------------------------------------------------------------------- |
| `android/` | The app: recording, typed entry and browsing results                |
| `api/`     | The Cloudflare Worker that takes submissions                        |
| `scoring/` | The nightly scoring job and the published dataset                   |
| `site/`    | The read-only results website                                       |
| `shared/`  | Catalog and data schemas used by the TypeScript parts               |
| `catalog/` | Consoles, players, driver sources and Thor models, as reviewed JSON |

## Licenses

The code is under the [MIT License](LICENSE). The published dataset is under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
