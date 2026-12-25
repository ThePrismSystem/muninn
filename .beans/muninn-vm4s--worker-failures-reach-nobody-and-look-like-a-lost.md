---
# muninn-vm4s
title: Worker failures reach nobody and look like a lost connection
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/app.ts has no top-level catch, so D1/R2/KV errors come back as Cloudflare's HTML 500, the app reads them as unreachable, and observability is off. Accepted sessions' R2 files only add to the budget, so a full budget silently parks every upload as busy. Answer JSON 500 with an internal code, count 5xx and budget refusals per day in D1 with no request data, and have the hourly intake print them and fail when uploads were refused.
