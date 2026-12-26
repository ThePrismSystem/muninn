---
# muninn-mhjd
title: "PR 9: Shared schemas state their invariants"
status: completed
type: epic
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-26T02:54:55Z
parent: muninn-jx99
---

Type-design findings in shared/ that let invalid records parse.

## Summary of Changes

Device keys and pseudonyms are distinct branded types. Stored records and exported sessions are unions on entry, so a typed run carries no stutters, and every session schema ties app to the player other. Lists that should not repeat are checked, and the published catalog schema is derived from the raw one.
