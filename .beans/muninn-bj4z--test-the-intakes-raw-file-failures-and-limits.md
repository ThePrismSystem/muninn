---
# muninn-bj4z
title: Test the intake's raw-file failures and limits
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:40:23Z
parent: muninn-e65w
---

scoring/src/intake.ts:337-340 (a 500 or network error must leave the session pending), :358 MAX_PER_RUN, and cli.ts:284 (out-of-budget intake exits 1) are untested.

## Summary of Changes

New tests: a pending session whose file read answers 500 or fails as a network error is listed as failed and never reported; one run checks at most 1,000 sessions and isn't out of budget; score intake exits 1 when the R2 read budget stops it. The fake APIs gained an unreachable file and an error status per route.
