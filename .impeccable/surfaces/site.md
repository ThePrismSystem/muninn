---
version: 1
slug: "site"
primary_target: "site"
related_targets: []
---

# Muninn website

## Scope

The read-only results website, built with Astro and served as Workers static assets.
Platform: web.
Visitor mode: Operate. Phone first, desktop second.

## Audience, task and constraints

- Visitors mostly arrive from a link someone posted on Reddit or Discord in answer to a
  driver question, often on a phone, landing on one player or game page.
- Results first: the front page opens straight into consoles and their players, each
  with its best driver, under a GPU group switch. A player is an emulator or a native
  port and carries a tag saying which; a player that runs several consoles is listed
  under each. One short line and a link point to the app for anyone who wants to
  contribute.
- Every player and game page has its own link preview showing the leading driver.
- Light and dark themes follow the visitor's system setting.
- The dataset download and the scoring method are one link away from every result.

## Direction contract

THESIS: The same splits world as the app. A linked player page answers the driver
question in the first screen as a timer readout, then shows the splits that back it.
It refuses the category default of a dashboard of cards and bar charts.

OWN-WORLD: Dark theme in timer black with panels one step up and hairline seams; light
theme on a cool paper white with the same roles darkened to pass contrast. Gold for the
best driver only, green and red with arrows for ahead of or behind stock, blue for
links and the focus ring only (selection uses a neutral fill), orange for glitch flags. Archivo for words, Azeret Mono for measured
numbers.

STORY: A visitor from a link sees the recommended driver and how sure Muninn is, checks
the game they care about, and leaves with a driver name and a link to its release.

FIRST VIEWPORT: On a phone: a slim header with the wordmark and a GPU group switch; the
player name with its console and tag; the timer readout with "Use KIMCHI Turnip v26.1.0" and the gain in large
gold mono digits; the device count and data status in one line; then the first splits
rows. On desktop the readout sits right of the splits list, as in the app.

FORM: Speedrun splits, position 1 on my ordered list, chosen by the maintainer.
seed:5c49cbc8e515c7ad

Signature interaction: the per-game delta graph. Choosing a driver draws its lead or
deficit against stock game by game, green above the line and red below, with gold
points where it is the best driver.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
