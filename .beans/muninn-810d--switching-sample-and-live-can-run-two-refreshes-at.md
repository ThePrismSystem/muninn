---
# muninn-810d
title: Switching Sample and Live can run two refreshes at once
status: todo
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-21T15:37:19Z
parent: muninn-r7lw
---

Debug builds only. A Mutex in `LiveSource.refresh` fixes it. From the app results final review (#10).
