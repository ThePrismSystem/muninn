---
# muninn-472h
title: sessionInfo depends on the caller having checked the setup
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:11:03Z
parent: muninn-i8nr
---

session/Edits.kt:33-55 uses six checkNotNull calls. Return a ready setup with non-null fields from the setup check.

## Summary of Changes

Setup.ready() gives a ReadySetup with every choice Start needs as a non-null field, or null while one is missing. sessionInfo takes it in place of a Setup and six checkNotNull calls, and Start starts no session without one.
