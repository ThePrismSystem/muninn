---
# muninn-17lt
title: Two results-screen comments say the wrong thing
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:03:59Z
parent: muninn-9sx2
---

ui/screens/PlayerScreen.kt:53 states the update condition backwards (it fires when the published data is newer than the app can read). app/ScreenViews.kt:16 says the method and the data, but METHOD_URL is only /method/.

## Summary of Changes

Reworded both comments to match the code.
