---
# muninn-810d
title: Switching Sample and Live can run two refreshes at once
status: completed
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-21T15:39:35Z
parent: muninn-r7lw
---

Debug builds only. A Mutex in `LiveSource.refresh` fixes it. From the app results final review (#10).

## Summary of Changes

Already settled in dc75e4b, "fix(android): settle the deferred minors from the final review", before this bean was written.
