---
# muninn-azl5
title: A session id the route accepts stops the hourly check
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/app.ts:98 accepts any 8-4-4-4-12 hex id; shared's z.uuid() needs RFC version and variant digits. A self-registered device can PUT 00000000-0000-0000-0000-000000000001, and every intake page then fails to parse. Define one sessionId in shared/src/fields.ts, use it in every schema, and make the route accept only what it accepts.
