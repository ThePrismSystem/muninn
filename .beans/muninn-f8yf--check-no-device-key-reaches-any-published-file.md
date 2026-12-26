---
# muninn-f8yf
title: Check no device key reaches any published file
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:47:17Z
parent: muninn-e65w
---

scoring/src/cli.test.ts:222 checks sessions.json only. Assert the same for dataset.json, runs.csv and catalog.json.

## Summary of Changes

The build test now checks dataset.json, sessions.json, runs.csv and catalog.json for each of its four device keys.
