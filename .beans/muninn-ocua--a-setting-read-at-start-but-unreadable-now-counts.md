---
# muninn-ocua
title: A setting read at Start but unreadable now counts as unchanged
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T22:56:35Z
parent: muninn-i8nr
---

session/DeviceSettings.kt:91-95 returns no change when the current value is null or unknown. Hold the run with a way to skip.

## Summary of Changes

settingChanges names a setting read at Start that can't be read now as a change with no current value, and Record says Muninn can't read it. When every change is of that kind, the held run offers Run anyway, which lets the unread settings pass until that run is saved; the next run checks again. A setting that moved still holds the run.
