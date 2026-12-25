---
# muninn-wr4j
title: The bottom screen keeps a driver the refreshed player no longer lists
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:52:41Z
parent: muninn-9sx2
---

app/Navigation.kt:47 re-focuses only when focusedDriver is null. Re-run the focus when the focused driver isn't among the top screen's rows.

## Summary of Changes

AppState.topDrivers lists the drivers the top screen shows; focused() takes its first, and a refresh refocuses whenever the focused driver isn't among them.
