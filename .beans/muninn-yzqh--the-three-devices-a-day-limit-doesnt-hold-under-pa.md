---
# muninn-yzqh
title: The three-devices-a-day limit doesn't hold under parallel requests
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/devices.ts:55-59 checks with list() then writes with put() on eventually consistent KV, so parallel registrations all pass. The D1 count from the KV fix has to be atomic.
