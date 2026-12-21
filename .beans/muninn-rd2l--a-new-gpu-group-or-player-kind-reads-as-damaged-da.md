---
# muninn-rd2l
title: A new GPU group or player kind reads as damaged data
status: completed
type: bug
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:39:35Z
parent: muninn-slzi
---

An unknown GPU group or player kind fails the dataset parse, and the app shows the data as
damaged. Once the alpha ships, adding either to the catalog breaks every installed copy.
Decide before the first release whether unknown entries are skipped or bump
`formatVersion`. From the app results final review (#9).

## Summary of Changes

Already settled in dc75e4b, "fix(android): settle the deferred minors from the final review", before this bean was written.
