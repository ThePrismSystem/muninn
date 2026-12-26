# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

The read-only results website is a second surface on the web. Its surface brief records
that.

## Stack

- App: Kotlin with Jetpack Compose, min SDK 33, Shizuku for frame capture. (Delegated:
  chosen because the Thor runs Android 13 and Compose is the current native toolkit.)
- Website: Astro static pages with no client JavaScript, served as Workers static
  assets. (The maintainer chose Astro.)
- Backend: Cloudflare Worker and D1, with a nightly GitHub Action for scoring. (The
  maintainer chose Cloudflare.)

## Users

The primary user is an AYN Thor owner who wants to know which custom GPU driver to use
for the emulator or native port they're about to play. They open Muninn, find their
emulator, read the recommended driver, and leave. Most visits are short and end in a
decision.

The secondary user is a contributor: an owner who tinkers, has Shizuku running, and
records head-to-head sessions to add data. Recording is always reachable but never leads.

Website visitors mostly arrive from a link someone posted on Reddit or Discord in answer
to a driver question, often on a phone.

## Product Purpose

There are about eight community GPU drivers for the Thor and no published numbers on
which one works best where, so owners pick by rumor. Muninn collects driver comparisons
from owners, scores every driver against the stock driver, and recommends one for each
emulator and game. Success is a Thor owner trusting Muninn's answer enough to switch
drivers because of it.

## Positioning

Every result comes from head-to-head sessions: the same person, the same spot in the same
game, several drivers back to back, measured by the app rather than read off an overlay.
Scores are relative to stock, combined with methods taken from established benchmarks,
and the full dataset is published every night, so anyone can check the math.

## Operating Context

- The app runs on the Thor itself: a 6-inch 1080p top screen at up to 120 Hz and a
  3.92-inch bottom screen at 60 Hz. It is held like a controller and used between or
  during play sessions.
- Recording happens while an emulator is in the foreground. Muninn's controls appear in
  a floating overlay. The user switches drivers inside each emulator, since Muninn can't
  do it for them.
- Website visitors read on phones and desktops, usually on a single emulator or game
  page someone linked to.

## Capabilities and Constraints

- Rankings are per Thor GPU group (Adreno 740 for Base, Pro and Max; Adreno 650 for the
  Lite), per emulator, and optionally per game.
- Each driver row shows its score against stock as a percentage, how many devices back
  it, whether the data is recorded or unverified (typed), a "maintainer-tested" label
  where it applies, and glitch flags.
- A combination shows results once three devices report it, or right away if the
  maintainer has tested it.
- Recording: pick the player, game, renderer, drivers and target frame rate. Muninn reads
  the performance mode, fan setting and clock caps from the Thor and asks only for what it
  can't read. Then each driver gets a 30-second warm-up, a 60-second capture, a glitch
  question, and a cooldown wait.
- Typed entry follows the same steps, with numbers typed instead of captured.
- No sign-in. Each device is identified by a hashed Android ID and a signing key that
  stays in the Thor's hardware keystore.
- Terms: "stock" is the Thor's built-in driver. A "driver" is a GitHub repository plus
  a release. A "session" is one head-to-head comparison. A "player" is anything that
  runs a game: an emulator (Eden Duo, NetherSX2) or a native port (Peanuts Native,
  Banana Native, Pocket Native). Each player carries a tag saying which it is.
- Browsing is organized by console first, then the players for that console. A player
  that covers several consoles appears under each one, with results for that console's
  games.

## Brand Commitments

- The name is Muninn, Odin's raven of memory. "Thor" stays out of the name so the app
  doesn't read as an official AYN product.
- All copy goes through the humanizer skill: plain, specific, no hype.

## Evidence on Hand

- No real results exist yet. The maintainer will record the launch data on their own
  Thor. Any numbers in mockups are synthetic and must be labeled that way.
- Real driver names and sources: Mr. Purple Turnip, KIMCHI Turnip, whitebelyash Turnip
  CI, Weab-chan Freedreno CI, GameHub Adreno 8xx, StevenMXZ, and Balemuni Turnip.
- Real emulators and ports in scope: Eden Duo, Cemu, NetherSX2, Azahar, Azahar RF,
  Asterwake, Peanuts Native, Banana Native, Pocket Native, hakuX, PPSSPP Duo, Vita3K+,
  WatermelonDS, Xendroid+, aPS3e, ARMSX1, ARMSX2, ARMSX3, Dolphin, DolphinCS,
  DuckStation and RetroArch cores. GameNative and DroidDeck follow once there's a PC
  games list.
- No logo, testimonials, press or user counts exist. Don't invent any.

## Product Principles

- The answer comes first. A visitor should see the recommended driver before any other
  detail.
- Show the evidence behind every number: device count, recorded or typed, flags, and a
  path to the raw data.
- Broken beats fast. A driver that glitches a game is flagged, whatever its score.
- Contributing should feel like a short, guided ritual, not a lab procedure.
- Nothing personal is collected or shown.

## Accessibility & Inclusion

- The app must be fully usable with the Thor's D-pad and buttons, with visible focus on
  every control. Touch works everywhere too.
- Text follows the system font size.
- Glitch flags and recorded or typed status never rely on color alone.
