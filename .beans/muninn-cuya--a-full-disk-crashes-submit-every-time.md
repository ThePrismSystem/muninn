---
# muninn-cuya
title: A full disk crashes Submit every time
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:12:48Z
parent: muninn-jls8
---

session/SessionStore.kt:28 and submit/Outbox.kt:67 throw IOException that app/SessionViewModel.kt doesn't catch. Show a status instead.

## Summary of Changes

Every save of the session and every add to the outbox goes through one helper that catches the storage's IOException. The session goes on in memory, Record shows that it isn't saved, and the next write that works clears the line. Submit holds on to the session until the outbox has it.
