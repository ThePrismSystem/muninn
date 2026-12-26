---
# muninn-64sh
title: Copying a typed submission into a recorded one can drop a field
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T22:41:38Z
parent: muninn-jls8
---

session/Start.kt:29-49 copies 17 fields; three have defaults, so a missed one compiles. Add a test that every field survives.

## Summary of Changes

SubmissionTest builds a typed and a recorded session with every optional field set (fan speed, clocks, an app outside the catalog) and checks the two submissions match but for entry. Dropping clocks from the copy fails it.
