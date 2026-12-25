---
# muninn-motk
title: Test IPs collide and one test waits on the wall clock
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:02:55Z
parent: muninn-59iu
---

api/test/fixtures.ts:149 newIp() has 16 random bits, so per-IP limit tests can collide; app.test.ts:98 sleeps up to 3 s to align with the limiter. Use random 2001:db8::/64 addresses and a fake rate limit for router tests.

## Summary of Changes

newIp() gives a fresh address in its own random 2001:db8::/64, so per-network limits in different tests can't collide. The router's rate limit tests run on a fake limiter that counts 30 a key with no window, so nothing waits on the wall clock. A new test covers an IPv4 address mapped into IPv6 counting as the IPv4 address.
