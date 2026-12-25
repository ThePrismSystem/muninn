---
# muninn-dd38
title: The method page assumes the default weights
status: todo
type: bug
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-eedx
---

site/src/pages/method.astro:18-22,56,86 prints typedWeight as a share of recorded runs and the run-score weights as percentages, assuming recordedWeight is 1 and the weights sum to 1.
