---
# muninn-glpt
title: A session can hold both kinds of run
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T22:41:38Z
parent: muninn-jls8
---

session/Flow.kt:88-102 allows a TypedRun in a recorded session, which toSubmission would drop. Tie the run type to the entry.

## Summary of Changes

Session requires every run to match its entry: typed runs in a typed session, recorded runs in a recorded one. A mixed session can't be built, and a session file that mixes them is set aside like any file Muninn can't read, so toSubmission can no longer drop a run. A test that built a typed session from recorded runs now uses typed ones.
