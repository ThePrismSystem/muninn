---
# muninn-5gv4
title: One network can use up KV's daily lists and block registrations
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:45:54Z
parent: muninn-59iu
---

api/src/devices.ts:55 calls REGISTRATIONS.list() on every unknown-device registration, refused ones too. The free plan allows 1,000 lists a day, so one IP at the public rate uses them up in about 34 minutes and every new owner gets a 500 until midnight UTC. Count registrations in D1 with one conditional statement.

## Summary of Changes

Registrations are counted in a new D1 registrations table (migration 0002) with one conditional INSERT ... SELECT, so a registration costs no KV list operations. The REGISTRATIONS KV binding is gone from the Worker and wrangler.jsonc; the two KV namespaces can be deleted in Cloudflare.
