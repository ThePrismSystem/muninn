---
# muninn-hfzt
title: Publish each player's top run per game
status: in-progress
type: task
priority: high
tags:
  - shared
  - scoring
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:33:31Z
parent: muninn-kmka
---

The dataset holds per-driver averages for each player and game, not single runs. Add each
player's top run by average fps for each game: the driver, average fps, 1% low, stutters a
minute, Thor model, performance mode, fan, clock caps, player version, and whether it was
recorded or typed. Touches the shared schema, scoring and the app's parser.
