---
# muninn-yclf
title: The propose job trusts the names in its artifact
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/src/requests.ts:22 accepts any name, while plainName runs in another job. Validate names with the same character class and cap in one schema.
