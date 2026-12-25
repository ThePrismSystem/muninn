---
# muninn-64sh
title: Copying a typed submission into a recorded one can drop a field
status: todo
type: task
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-jls8
---

session/Start.kt:29-49 copies 17 fields; three have defaults, so a missed one compiles. Add a test that every field survives.
