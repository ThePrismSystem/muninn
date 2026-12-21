# Muninn

[![codecov](https://codecov.io/gh/ThePrismSystem/muninn/graph/badge.svg?token=JGMOOFD1QY)](https://codecov.io/gh/ThePrismSystem/muninn)

The AYN Thor can load about eight community GPU drivers, but nobody publishes numbers
on which one works best in which emulator or native port. Muninn collects head-to-head
driver comparisons from Thor owners, scores each driver against the stock driver, and
shows which one to use for each player and game.

It's an Android app that records comparisons and shows results, plus a read-only
website with the same results.

## Status

Muninn is getting ready for its first alpha release. Recording, typed sessions, scoring and
the website work, but no results are published yet. The design is in
[docs/superpowers/specs/2026-12-10-muninn-design.md](docs/superpowers/specs/2026-12-10-muninn-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## Install

Muninn is for the AYN Thor. Each release is an APK on the
[Releases page](https://github.com/ThePrismSystem/muninn/releases), and
[Obtainium](https://obtainium.imranr.dev/) can install it and keep it up to date:

1. In Obtainium, add an app with the address `https://github.com/ThePrismSystem/muninn`.
2. Turn on Include prereleases, since every alpha is one.
3. Install Muninn.

You can browse results right away. Recording needs [Shizuku](https://shizuku.rikka.app/), a
free app that lets Muninn read frame timings:

1. Install Shizuku and start it, following
   [its setup guide](https://shizuku.rikka.app/guide/setup/). It has to be started again after
   every reboot unless it's set to start at boot.
2. Open Record in Muninn. It names the next thing it needs: allowing Muninn in Shizuku, then
   letting it draw over other apps, for the bar it shows during a run.
3. Android also asks whether Muninn may send notifications. Recording works either way.

## Compare drivers

A session compares drivers in one player and one game. Pick the player, the game and the
drivers in Record, then play the same spot once per driver:

1. Muninn opens the player with a small bar on top. Switch the driver in the player's own
   settings and go back to your spot.
2. Tap Start warm-up. After 30 seconds, Muninn records a minute of play.
3. Say how the run looked, then carry on with the next driver.

Without Shizuku, start a typed session: play about 90 seconds per driver and type in the
average FPS from the player's overlay. Typed sessions are marked unverified and count half as
much as recorded ones.

## What Muninn sends

With each session, Muninn sends the Thor model and its Android build, the player's version, the
performance, fan and clock settings, the temperatures, and each run's frame times or typed
numbers. Frame times stay private. Muninn also sends the Thor's Android ID, and the server
keeps only a keyed hash of it. The list of games Muninn finds on the Thor is never sent.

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
