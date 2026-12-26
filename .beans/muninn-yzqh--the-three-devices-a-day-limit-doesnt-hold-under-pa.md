---
# muninn-yzqh
title: The three-devices-a-day limit doesn't hold under parallel requests
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:45:54Z
parent: muninn-59iu
---

api/src/devices.ts:55-59 checks with list() then writes with put() on eventually consistent KV, so parallel registrations all pass. The D1 count from the KV fix has to be atomic.

## Summary of Changes

The count and the insert are one statement in the same batch as the cleanup of day-old rows, so parallel registrations can't pass the limit together. A test sends six at once from one network and gets three 201s.
