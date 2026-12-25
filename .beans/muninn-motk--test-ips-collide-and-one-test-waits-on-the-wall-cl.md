---
# muninn-motk
title: Test IPs collide and one test waits on the wall clock
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/test/fixtures.ts:149 newIp() has 16 random bits, so per-IP limit tests can collide; app.test.ts:98 sleeps up to 3 s to align with the limiter. Use random 2001:db8::/64 addresses and a fake rate limit for router tests.
