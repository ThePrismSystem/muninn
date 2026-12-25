---
# muninn-i3mt
title: Type the API's responses against the shared schemas
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/http.ts:21 json(body: unknown); admin.ts:52-66, sessions.ts:44-46 and intake.ts:37-44 build shared shapes untyped. Use the shared types so a schema rename fails to compile.
