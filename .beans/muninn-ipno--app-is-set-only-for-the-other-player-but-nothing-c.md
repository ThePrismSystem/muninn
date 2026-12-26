---
# muninn-ipno
title: app is set only for the other player, but nothing checks it
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:50:04Z
parent: muninn-mhjd
---

shared/src/runs/schema.ts:141-142. Enforce it in the schema.

## Summary of Changes

submissionSchema, sessionRecordSchema and sessionSchema refuse a session whose app doesn't match its player: an app is required for the player other and refused for a catalog player. A test covers each schema.
