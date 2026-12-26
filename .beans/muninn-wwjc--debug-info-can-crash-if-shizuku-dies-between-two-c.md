---
# muninn-wwjc
title: Debug info can crash if Shizuku dies between two calls
status: completed
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-26T01:38:25Z
parent: muninn-i8nr
---

From #14.

## Summary of Changes

Debug info reads Shizuku's status, then asks for permission, and either call threw if Shizuku went away after the ping. AndroidShizuku now runs both through answered(), which gives null for the IllegalStateException Shizuku throws without a binder and for its wrapped RemoteException. A permission check that gets no answer reads as Not running, and the request asks nothing. ShizukuShell's bind uses the same helper.
