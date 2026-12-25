---
# muninn-q2um
title: Local file writes aren't synced before the rename
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

data/AtomicFiles.kt:29-47. After a power cut the renamed file can be empty. Sync before moving.
