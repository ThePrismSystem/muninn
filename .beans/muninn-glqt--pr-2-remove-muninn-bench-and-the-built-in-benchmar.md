---
# muninn-glqt
title: "PR 2: Remove Muninn Bench and the built-in benchmark"
status: completed
type: epic
priority: high
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T20:40:41Z
parent: muninn-jx99
---

The owner scrapped the built-in benchmark on 2026-12-25. Remove Muninn Bench, its contract, the renderer, the player profiles and everything that only served them.

## Summary of Changes

Muninn Bench, its contract, the C++ renderer, the libadrenotools submodule, the player profiles, Muninn's benchmark code and Debug info's Bench sections are gone, along with the driver package rules, the CI and coverage wiring that served them, and their docs. The benchmark's beans are scrapped.
