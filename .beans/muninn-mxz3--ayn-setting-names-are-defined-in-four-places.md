---
# muninn-mxz3
title: AYN setting names are defined in four places
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

session/Setup.kt:18-19 and DeviceSettings.kt:9-12 repeat the labels and codes that shared/src/runs/settings.ts publishes. One Kotlin definition, pinned to the TS labels by a fixture.
