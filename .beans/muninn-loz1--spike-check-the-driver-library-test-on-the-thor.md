---
# muninn-loz1
title: "Spike: check the driver library test on the Thor"
status: todo
type: task
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:37:05Z
parent: muninn-ay3o
---

An app that can switch drivers ships libadrenotools' hook libraries (`libhook_impl.so`,
`libmain_hook.so` and the others) in its APK, and Muninn can list an installed APK's files
without Shizuku. Check on the Thor that the test picks out every installed player and
leaves ordinary apps out, split APKs included. Throwaway code.
