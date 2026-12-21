---
# muninn-hfzt
title: Publish each player's top run per game
status: completed
type: task
priority: high
tags:
  - shared
  - scoring
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:49:38Z
parent: muninn-kmka
---

The dataset holds per-driver averages for each player and game, not single runs. Add each
player's top run by average fps for each game: the driver, average fps, 1% low, stutters a
minute, Thor model, performance mode, fan, clock caps, player version, and whether it was
recorded or typed. Touches the shared schema, scoring and the app's parser.

## Summary of Changes

Each player's games in `dataset.json` now carry `topRun`: the fastest run that finished without
major glitches, recorded runs before typed ones, with the driver, Thor model, target, player
version, performance mode, fan and ClusterTune caps. Settings Muninn doesn't know are left out,
because phones send them as free text. The app reads the field, and data without it still loads.
The sample gained Asterwake and Cherry Native.
