---
# muninn-bj4z
title: Test the intake's raw-file failures and limits
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/src/intake.ts:337-340 (a 500 or network error must leave the session pending), :358 MAX_PER_RUN, and cli.ts:284 (out-of-budget intake exits 1) are untested.
