---
# muninn-sv8y
title: Ask for notification permission
status: completed
type: bug
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:02:43Z
parent: muninn-slzi
---

Muninn never declares or asks for `POST_NOTIFICATIONS`, so its recording and benchmark
notifications don't show on Android 13 and later. Found in the final review of #21.

## Summary of Changes

Muninn declares `POST_NOTIFICATIONS` and asks for it when the owner starts a recorded session.
The session opens whatever the answer. Checked on the emulator: with it denied, the bar showed
and a full minute was recorded.
