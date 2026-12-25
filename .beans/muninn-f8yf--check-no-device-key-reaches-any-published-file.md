---
# muninn-f8yf
title: Check no device key reaches any published file
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/src/cli.test.ts:222 checks sessions.json only. Assert the same for dataset.json, runs.csv and catalog.json.
