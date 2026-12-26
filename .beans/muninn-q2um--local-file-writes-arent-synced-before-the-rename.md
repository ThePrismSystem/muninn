---
# muninn-q2um
title: Local file writes aren't synced before the rename
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:04:36Z
parent: muninn-jls8
---

data/AtomicFiles.kt:29-47. After a power cut the renamed file can be empty. Sync before moving.

## Summary of Changes

AtomicFiles writes each file through a FileOutputStream and syncs it before the rename, so a power cut can't leave the renamed file empty. A unit test can't watch fsync, so the existing write tests cover the change.
