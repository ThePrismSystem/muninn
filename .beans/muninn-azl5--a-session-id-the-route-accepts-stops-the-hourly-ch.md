---
# muninn-azl5
title: A session id the route accepts stops the hourly check
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:44:02Z
parent: muninn-59iu
---

api/src/app.ts:98 accepts any 8-4-4-4-12 hex id; shared's z.uuid() needs RFC version and variant digits. A self-registered device can PUT 00000000-0000-0000-0000-000000000001, and every intake page then fails to parse. Define one sessionId in shared/src/fields.ts, use it in every schema, and make the route accept only what it accepts.

## Summary of Changes

Added SESSION_ID_PATTERN and sessionId to shared/src/fields.ts: a lowercase UUID with RFC 9562 version and variant digits. Every schema that held z.uuid() now uses sessionId, and the API's routes match the same pattern, so an id the route takes always parses in the hourly check. A test checks the two agree on ids each side used to read differently.
