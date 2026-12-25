---
# muninn-t2ro
title: Test status refreshes that fail and disk failures as root
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-jls8
---

Outbox.kt:85 refreshStatuses with Unreachable or Refused is untested. OutboxTest and LiveSourceTest fake disk failures with setWritable(false), a no-op as root. Inject a failing store.
