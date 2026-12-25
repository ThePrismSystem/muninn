---
# muninn-2okb
title: Remove the benchmark and the player profiles from Muninn
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:20:48Z
parent: muninn-glqt
---

Delete the app's benchmark/ and profile/ packages, BenchmarkService, the Bench permission and binding, and Debug info's Driver packages and Scene benchmark sections with their tests.

## Summary of Changes

Deleted the app's benchmark/ and profile/ packages, BenchmarkService, the Bench permission, package query and binding, and Debug info's Driver packages and Scene benchmark sections and their buttons, with their tests. The Shizuku service no longer reads the GPU's clock, temperature or thermal level, which only the benchmark sampled, and Other app no longer filters out Muninn's own packages, which only kept Muninn Bench out.
