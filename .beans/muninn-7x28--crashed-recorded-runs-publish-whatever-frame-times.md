---
# muninn-7x28
title: Crashed recorded runs publish whatever frame times they carry
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:34:56Z
parent: muninn-e65w
---

shared/src/scoring/score.ts:127 and scoring/src/rules.ts:224 skip every frame-time rule for crashed runs, so [0, 1] publishes as 1e9 fps in the downloads. Give crashed recorded runs null metrics, or apply the order and cap rules to them.

## Summary of Changes

measureRuns gives a crashed recorded run null metrics whatever frame times it carries, since those frames pass no frame time rule. A crash's [0, 1] no longer publishes as 1e9 FPS.
