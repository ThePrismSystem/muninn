---
# muninn-a7jz
title: An outbox file that no longer decodes is never sent, shown or removed
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:06:20Z
parent: muninn-jls8
---

submit/Outbox.kt:54-60 skips any file that fails to decode, with the default strict Json. An update that drops a field, or a downgrade, makes waiting sessions vanish. Decode local files leniently and list unreadable ones so the owner can discard them.

## Summary of Changes

The outbox decodes its files ignoring fields this version lacks, and Outbox.unreadable() lists the ids of files it still can't read. Record lists each as a session Muninn can't read, with Discard, until the owner removes it.
