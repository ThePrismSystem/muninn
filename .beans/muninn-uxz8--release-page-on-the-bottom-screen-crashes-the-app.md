---
# muninn-uxz8
title: Release page on the bottom screen crashes the app
status: todo
type: bug
priority: critical
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:39:21Z
parent: muninn-9sx2
---

BottomScreenPresentation.kt:29, ui/components/Links.kt:24. The bottom screen's ComposeView uses the Presentation's display context, not an Activity, so Compose's AndroidUriHandler calls startActivity without FLAG_ACTIVITY_NEW_TASK and Android throws AndroidRuntimeException. rememberOpenLink catches only IllegalArgumentException.

Fix: provide LocalUriHandler backed by the activity in the Presentation's content.
