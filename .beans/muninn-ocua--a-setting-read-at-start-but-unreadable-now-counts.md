---
# muninn-ocua
title: A setting read at Start but unreadable now counts as unchanged
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

session/DeviceSettings.kt:91-95 returns no change when the current value is null or unknown. Hold the run with a way to skip.
