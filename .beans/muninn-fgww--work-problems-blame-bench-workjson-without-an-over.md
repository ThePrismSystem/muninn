---
# muninn-fgww
title: Work problems blame bench-work.json without an override
status: scrapped
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:18Z
updated_at: 2026-12-25T20:26:25Z
parent: muninn-oaxe
---

Every work problem reads "bench-work.json: ..." even without an override file, so a typed Record target below 10 fps blames a file that doesn't exist (BenchmarkRun.kt:113). From #22's final review.

## Reasons for Scrapping

The owner dropped the built-in benchmark on 2026-12-25. Muninn Bench, the scene renderer, the player profiles and Muninn's benchmark code were removed in the audit remediation (epic muninn-glqt), so this has nothing left to apply to.
