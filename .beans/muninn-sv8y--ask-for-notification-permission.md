---
# muninn-sv8y
title: Ask for notification permission
status: todo
type: bug
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:37:05Z
parent: muninn-slzi
---

Muninn never declares or asks for `POST_NOTIFICATIONS`, so its recording and benchmark
notifications don't show on Android 13 and later. Found in the final review of #21.
