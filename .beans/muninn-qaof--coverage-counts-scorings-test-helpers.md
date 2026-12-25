---
# muninn-qaof
title: Coverage counts scoring's test helpers
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:48:16Z
parent: muninn-e65w
---

scoring/vitest.config.ts includes src/testing/**. Exclude it.

## Summary of Changes

scoring/vitest.config.ts leaves src/testing out of coverage, so the fakes and fixtures no longer count toward it.
