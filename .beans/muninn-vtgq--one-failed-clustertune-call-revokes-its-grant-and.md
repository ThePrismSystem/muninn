---
# muninn-vtgq
title: One failed ClusterTune call revokes its grant and turns off the cap hold
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

device/SettingsReader.kt:95-108 treats any failure as no API: the grant flips to false, UI says Not installed, and settingChanges (DeviceSettings.kt:115) stops comparing caps. Only an explicit denial changes the grant, and a session that started with ClusterTune holds the run when caps can't be read.
