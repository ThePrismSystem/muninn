---
# muninn-8t7c
title: Lists that should be unique aren't checked
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:54:35Z
parent: muninn-mhjd
---

requestedApp.libraries, clocks.cpu firstCore, and a player's consoles and packages (shared/src/runs/schema.ts:67,92,126; catalog/schema.ts:30-31).

## Summary of Changes

shared's distinct() backs a no-repeats rule on a requested app's libraries, the clock caps' clusters (by first core), and a player's consoles, packages and renderers. The app drops a cluster ClusterTune repeats before it builds the caps, so its uploads still pass. Tests cover each list on both sides.
