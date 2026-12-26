---
# muninn-civz
title: Stored records lose the typed/recorded split
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:50:04Z
parent: muninn-mhjd
---

shared/src/runs/schema.ts:155-191 lets a typed run carry stutters. Discriminate records on entry as submissions are.

## Summary of Changes

Stored records and exported sessions are unions on entry, as submissions are: a recorded run keeps nullable metrics, and a typed run has the average the owner typed and no stutters. toRecord builds each kind (measureRuns, which nothing else called, is folded into it), publish's release filter and the scoring fixtures keep each session's kind of run, and settle drops the stored fields before parsing the record. Tests refuse typed runs with stutters or without an average and recorded runs under a typed entry.
