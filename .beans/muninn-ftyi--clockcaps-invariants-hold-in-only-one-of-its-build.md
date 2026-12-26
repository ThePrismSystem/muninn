---
# muninn-ftyi
title: ClockCaps invariants hold in only one of its builders
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:12:27Z
parent: muninn-i8nr
---

session/ClockReadings.kt:104-145. sysfsCaps doesn't apply the core range or cluster limit clusterTuneCaps does. Check them where caps are built.

## Summary of Changes

clusterTuneCaps and sysfsCaps both build their caps through clockCaps, which keeps only clusters whose first core is in 0..15, at most 8 of them, and gives null when none is left, as the contract requires. Caps read from Android's files now follow the same limits.
