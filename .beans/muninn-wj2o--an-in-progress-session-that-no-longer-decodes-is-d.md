---
# muninn-wj2o
title: An in-progress session that no longer decodes is deleted without a word
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

session/SessionStore.kt:17-25 deletes the file on a decode failure. Decode leniently, move an unreadable file aside, and tell the owner.
