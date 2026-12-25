---
# muninn-yclf
title: The propose job trusts the names in its artifact
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:41:40Z
parent: muninn-e65w
---

scoring/src/requests.ts:22 accepts any name, while plainName runs in another job. Validate names with the same character class and cap in one schema.

## Summary of Changes

playerRequestSchema takes as a name only plain words (plainName's character class, up to 50 code points) or a package name, so the propose job refuses an artifact name plainName couldn't have made. plainName and the schema share one character class.
