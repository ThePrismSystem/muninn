---
# muninn-3ord
title: App names with emoji tag characters get the whole session refused
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

session/DeviceModel.kt:22-32 filters invisible characters per UTF-16 unit, so supplementary format characters pass; the server's label works per code point and refuses them. Filter by code point and share a labels fixture both sides check.
