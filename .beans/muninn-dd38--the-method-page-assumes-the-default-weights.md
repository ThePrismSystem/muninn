---
# muninn-dd38
title: The method page assumes the default weights
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T02:30:13Z
parent: muninn-eedx
---

site/src/pages/method.astro:18-22,56,86 prints typedWeight as a share of recorded runs and the run-score weights as percentages, assuming recordedWeight is 1 and the weights sum to 1.

## Summary of Changes

The method page words its weights through weightText in site/src/lib/method.ts: typed runs as a share of recorded ones and the run score's two weights as shares of their sum, since scoring only compares them with each other. Tests cover non-default weights.
