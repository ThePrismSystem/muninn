---
# muninn-mxz3
title: AYN setting names are defined in four places
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:14:27Z
parent: muninn-i8nr
---

session/Setup.kt:18-19 and DeviceSettings.kt:9-12 repeat the labels and codes that shared/src/runs/settings.ts publishes. One Kotlin definition, pinned to the TS labels by a fixture.

## Summary of Changes

session/AynSettings.kt holds AYN's performance_mode and fan_mode codes with their menu names in one place; PERFORMANCE_MODES, FAN_SETTINGS and the readers come from it. shared/fixtures/ayn-settings.json pins them: shared's settings test checks the names against settings.ts, and AynSettingsTest checks the codes and names against the Kotlin maps.
