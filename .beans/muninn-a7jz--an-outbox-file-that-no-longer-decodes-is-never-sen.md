---
# muninn-a7jz
title: An outbox file that no longer decodes is never sent, shown or removed
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

submit/Outbox.kt:54-60 skips any file that fails to decode, with the default strict Json. An update that drops a field, or a downgrade, makes waiting sessions vanish. Decode local files leniently and list unreadable ones so the owner can discard them.
