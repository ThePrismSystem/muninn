---
# muninn-472h
title: sessionInfo depends on the caller having checked the setup
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

session/Edits.kt:33-55 uses six checkNotNull calls. Return a ready setup with non-null fields from the setup check.
