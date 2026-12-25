---
# muninn-qn8b
title: RunService retries a failing overlay four times a second
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:08:14Z
parent: muninn-i8nr
---

recording/RunService.kt:150-184 rebuilds the window on every phase update after addView throws. Stop until overlays are allowed again.

## Summary of Changes

runOverlays takes whether Muninn may draw over other apps, and shows neither the bar nor the panel without it. RunService passes Settings.canDrawOverlays, so it no longer builds a window that Android refuses on every phase update; the next update after the permission comes back adds them.
