---
# muninn-ebs0
title: The top run comes from one device with no multi-device checks
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:36:36Z
parent: muninn-e65w
---

scoring/src/top-run.ts:73. A single scripted session can set a game's published top run. Take the top run only from ranked driver and game rows.

## Summary of Changes

topRun takes the set of drivers ranked for the game and picks only their runs, so a single scripted session on an unranked driver can't set a game's published top run. A game with no ranked driver has none.
