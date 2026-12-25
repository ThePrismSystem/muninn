---
# muninn-wj2o
title: An in-progress session that no longer decodes is deleted without a word
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:12:48Z
parent: muninn-jls8
---

session/SessionStore.kt:17-25 deletes the file on a decode failure. Decode leniently, move an unreadable file aside, and tell the owner.

## Summary of Changes

SessionStore.read() decodes ignoring fields this version lacks. A file it still can't decode moves to session-unreadable.json, where a later version can try it, and Record's home says the session was set aside until the owner starts another.
