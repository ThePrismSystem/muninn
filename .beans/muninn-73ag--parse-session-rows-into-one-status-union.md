---
# muninn-73ag
title: Parse session rows into one status union
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:59:51Z
parent: muninn-59iu
---

api/src/admin.ts:12-19 and intake.ts:84-90 read status, record, issues and hold_pairs as independent columns with unchecked casts. Parse each row once into a discriminated union.

## Summary of Changes

api/src/rows.ts parses a session row once into a union by status: pending with nothing checked, accepted and held with a record, refused with issues, hidden with whatever it had. Approve, hide and the intake's result report read rows through it, so a row whose columns don't fit its status answers 500 and changes nothing. The held list keeps its own query.
