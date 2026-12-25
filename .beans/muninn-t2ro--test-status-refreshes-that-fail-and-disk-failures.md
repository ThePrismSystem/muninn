---
# muninn-t2ro
title: Test status refreshes that fail and disk failures as root
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T22:12:48Z
parent: muninn-jls8
---

Outbox.kt:85 refreshStatuses with Unreachable or Refused is untested. OutboxTest and LiveSourceTest fake disk failures with setWritable(false), a no-op as root. Inject a failing store.

## Summary of Changes

OutboxTest and LiveSourceTest fill an injected FillableFiles disk in place of setWritable(false), which does nothing as root, and the view model's storage tests use the same disks. The refresh of a status that fails is covered with muninn-xfvl.
