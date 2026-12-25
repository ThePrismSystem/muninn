---
# muninn-73ag
title: Parse session rows into one status union
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/admin.ts:12-19 and intake.ts:84-90 read status, record, issues and hold_pairs as independent columns with unchecked casts. Parse each row once into a discriminated union.
