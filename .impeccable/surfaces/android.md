---
version: 1
slug: "android"
primary_target: "android"
related_targets: []
---

# Muninn Android app

## Scope

The Muninn app on the AYN Thor. Top screen 1920 × 1080 at up to 120 Hz, designed at
960 × 540 dp. Bottom screen 1240 × 1080 at 60 Hz, designed at 620 × 540 dp.
Visitor mode: Operate.

## Audience, task and constraints

- Answer-seekers first: open the app, read the recommended driver for a player,
  leave. Browsing goes console first, then the players for that console. A player is
  an emulator or a native port and carries a tag saying which. A player that runs
  several consoles is listed under each.
- The app opens on the last player viewed. First launch opens the console list. Contributors second: record head-to-head sessions through Shizuku.
- Material 3 governs structure: navigation rail (Results, Record, Data), top app bar,
  chips, standard buttons, snackbars, dialogs only for decisions that must interrupt.
  System Back always works.
- Controller-first: every control is reachable with the D-pad, focus is always
  visible, and a legend of the face buttons sits along the bottom edge. Touch works
  everywhere. Text in sp.
- The bottom screen holds the game picker and the focused driver's detail. During
  recording it becomes the run timer when the player leaves it free.

## Direction contract

THESIS: Every driver is a split against stock's reference run. The app reads like a
speedrun timer the moment it opens: the answer is the clock, the drivers are the
splits. It refuses the category default of cards and progress bars on a stock Material
ground.

OWN-WORLD: Timer black ground, panels one step up, hairline seams, no shadows. Gold
marks the best driver and nothing else. Green and red mean ahead of or behind stock,
always with a drawn arrow and a sign. Blue is where you are: the focus ring on every
control, the current split, the current tab and destination. Primary buttons are a
chalk-white fill, never blue. Orange flags glitches, with an icon and words. Archivo for words, Azeret Mono
for every measured number.

STORY: The owner sees which driver to use for this player, how many devices back it
and whether it breaks anything, then leaves or opens a game. A contributor starts a
session and plays while the bottom screen times each driver like a split.

FIRST VIEWPORT: Top screen: rail on the left; a title row with the console switcher and GPU
group, then the console's players as tabs; the splits list across two thirds, rows unboxed, the focused row blue; the timer
readout in the right third, "Use KIMCHI Turnip v26.1.0" over the gain in large gold
mono digits. Bottom screen: game picker and the focused driver's delta graph. Button
legend along the bottom edge.

FORM: Speedrun splits, the timer and splits layout of LiveSplit and marathon overlays.
Position 1 on my ordered list, shown as Impeccable's pick and chosen by the maintainer.
seed:5c49cbc8e515c7ad

Signature interaction: during recording the bottom screen is a live split timer: the
countdown in large digits, the current driver as the blue split, finished drivers with
their deltas. The clock stays chalk white; whether the current driver is ahead of stock
shows only in its split row, with the arrow and sign. Motion: numbers settle to their value with a 300 ms ease-out on load,
focus moves with a 120 ms fade, timer digits change without animation, and the system
Remove animations setting cuts all of it.

Raised by the declined directions: from the developer console, each color does one
job. From the dance score, every delta and graph point sits at its exact value. From
the full-screen feed, one player's answer owns the top screen and L1 and R1 move to
the next player, already loaded. From the type specimen, size alone sets the hierarchy, and
rows have no boxes.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance

## Unresolved

- Whether the app ships a light scheme or stays dark only. Material asks for both; the
  use scene says dark.
