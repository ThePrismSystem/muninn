# Muninn

[![codecov](https://codecov.io/gh/ThePrismSystem/muninn/graph/badge.svg?token=JGMOOFD1QY)](https://codecov.io/gh/ThePrismSystem/muninn)

The AYN Thor can load about eight community GPU drivers, but nobody publishes numbers
on which one works best in which emulator or native port. Muninn collects head-to-head
driver comparisons from Thor owners, scores each driver against the stock driver, and
shows which one to use for each player and game.

It's an Android app that records comparisons and shows results, plus a read-only
website with the same results.

## Status

Muninn is getting ready for its first alpha release. The app takes recorded and typed
sessions, scoring runs every night and the website is up, but it has no results yet. The
design is in
[docs/superpowers/specs/2026-12-10-muninn-design.md](docs/superpowers/specs/2026-12-10-muninn-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## Install

Muninn is for the AYN Thor. Releases are APKs on the
[Releases page](https://github.com/ThePrismSystem/muninn/releases).
[Obtainium](https://obtainium.imranr.dev/) can install them and keep Muninn up to date: add
`https://github.com/ThePrismSystem/muninn` there as an app and turn on Include prereleases,
since every alpha is one.

To record sessions you also need [Shizuku](https://shizuku.rikka.app/), a free app that lets
Muninn read a game's frame times:

1. Install Shizuku and start it, following
   [its setup guide](https://shizuku.rikka.app/guide/setup/). Start it again after each reboot,
   unless you've set it to start at boot.
2. Open Record in Muninn, which asks for what it still needs. You allow Muninn in Shizuku, then
   let it draw over other apps so it can show a small bar during a run.

Android also asks about notifications when you start a recorded session. Recording works
whatever you answer.

## Compare drivers

A session compares drivers in one player and one game. Pick all of them in Record, then play
the same spot once with each driver:

1. Muninn opens the player with the bar on top. Switch the driver in the player's own settings
   and go back to your spot.
2. Tap Start warm-up. After 30 seconds, Muninn records a minute of play.
3. Say how the run looked, then go on to the next driver.

If you don't use Shizuku, start a typed session. Play about 90 seconds per driver and type in
the average FPS from the player's overlay. Typed sessions are marked unverified and count half
as much as recorded ones.

If your player isn't in the list, pick Other app at the end of it. Muninn shows the installed
apps that carry the library for loading custom drivers. Choose yours and the console it runs,
then record as usual. Muninn holds the session until the player is in its catalog, and counts it
from then on.

<!-- The app links to this heading (PRIVACY_URL in
android/app/src/main/kotlin/io/github/theprismsystem/muninn/app/StatusMessage.kt), so renaming
it breaks that link. -->

## What Muninn sends

Muninn registers your Thor with its Android ID, and the server keeps only a keyed hash of that
ID. Each session you send holds:

- the player and its version, the console, game, renderer, target frame rate and drivers
- the Thor's model, GPU and Android build, its performance mode, and its fan and clock settings
- for each run, the temperatures, how you said it looked, and its frame times or the numbers
  you typed
- for a player Muninn doesn't list, the app's name, its package name and which driver libraries it has

Frame times stay private. The rest of every accepted session is published each night under
CC BY 4.0, with your Thor under a pseudonym that stays the same across its sessions. The list
of games Muninn finds on your Thor is never sent, and neither is the list of your apps.

When you record a player Muninn doesn't list, a public pull request may ask for it. It gives the
app's name, package name, versions and consoles, and how many Thors and sessions it came from. It
doesn't name your Thor.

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
