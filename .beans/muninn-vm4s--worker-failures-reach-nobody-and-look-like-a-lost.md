---
# muninn-vm4s
title: Worker failures reach nobody and look like a lost connection
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:50:33Z
parent: muninn-59iu
---

api/src/app.ts has no top-level catch, so D1/R2/KV errors come back as Cloudflare's HTML 500, the app reads them as unreachable, and observability is off. Accepted sessions' R2 files only add to the budget, so a full budget silently parks every upload as busy. Answer JSON 500 with an internal code, count 5xx and budget refusals per day in D1 with no request data, and have the hourly intake print them and fail when uploads were refused.

## Summary of Changes

The router catches anything a handler or the rate limiter throws and answers JSON 500 with the new internal code, which the app reads as busy. Migration 0003 adds a failures table that counts, per UTC day and with no request data, the Worker's errors and the uploads refused for the R2 budget, kept for a week. GET /v1/intake/failures (intake token) lists them, and score intake prints them and fails when an upload was refused today or yesterday. Observability stays off.
