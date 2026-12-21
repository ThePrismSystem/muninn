---
# muninn-mebt
title: Recheck stored sessions after a schema change
status: todo
type: task
priority: low
tags:
  - api
  - scoring
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-21T15:37:19Z
parent: muninn-r7lw
---

Stored bodies aren't checked again against later schema changes, so an old body could fail
the export's parse after a breaking change. Ruling from the API plan's final review.
