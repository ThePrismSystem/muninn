---
# muninn-glpt
title: A session can hold both kinds of run
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-jls8
---

session/Flow.kt:88-102 allows a TypedRun in a recorded session, which toSubmission would drop. Tie the run type to the entry.
