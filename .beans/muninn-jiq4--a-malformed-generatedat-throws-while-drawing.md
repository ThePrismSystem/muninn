---
# muninn-jiq4
title: A malformed generatedAt throws while drawing
status: todo
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-21T15:37:19Z
parent: muninn-r7lw
---

`formatUpdated` parses `generatedAt` in composition, so a bad timestamp throws there rather than at parse time. From the app results final review (#12).
