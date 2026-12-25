---
# muninn-5gv4
title: One network can use up KV's daily lists and block registrations
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/devices.ts:55 calls REGISTRATIONS.list() on every unknown-device registration, refused ones too. The free plan allows 1,000 lists a day, so one IP at the public rate uses them up in about 34 minutes and every new owner gets a 500 until midnight UTC. Count registrations in D1 with one conditional statement.
