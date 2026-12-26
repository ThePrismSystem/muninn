---
# muninn-4chh
title: The shell service's timeout doesn't cover a hung read
status: completed
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-26T01:35:43Z
parent: muninn-i8nr
---

The service's 5-second process timeout doesn't cover a read that hangs; dumpsys's own timeout does. From #14.

## Summary of Changes

ShellService now runs each command through runBounded: a watchdog kills the process after 5 seconds, which ends a read that would otherwise wait on it for good, and the call throws IllegalStateException, which binder carries back. ShizukuShell turns that into ShellUnavailable, which every caller already handles. BoundedRunTest runs real processes: output, the byte cap, and a sleep that gets killed.
