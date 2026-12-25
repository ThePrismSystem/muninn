---
# muninn-4chh
title: The shell service's timeout doesn't cover a hung read
status: todo
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-25T19:39:30Z
parent: muninn-i8nr
---

The service's 5-second process timeout doesn't cover a read that hangs; dumpsys's own timeout does. From #14.
