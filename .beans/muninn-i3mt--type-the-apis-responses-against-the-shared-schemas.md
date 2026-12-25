---
# muninn-i3mt
title: Type the API's responses against the shared schemas
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:58:18Z
parent: muninn-59iu
---

api/src/http.ts:21 json(body: unknown); admin.ts:52-66, sessions.ts:44-46 and intake.ts:37-44 build shared shapes untyped. Use the shared types so a schema rename fails to compile.

## Summary of Changes

json() takes an ApiAnswer, the union of the shared response types (new type exports for each schema, plus deviceVisibilitySchema for the device hide and show answer), so a handler answering in a shape no schema gives, or with a renamed field, fails to compile. A type test pins that.
