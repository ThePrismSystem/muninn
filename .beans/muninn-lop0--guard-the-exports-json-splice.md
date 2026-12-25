---
# muninn-lop0
title: Guard the export's JSON splice
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:04:21Z
parent: muninn-59iu
---

api/src/export.ts:15-18 splices record.slice(1) after a prefix, assuming a non-empty object. Check the shape before splicing.

## Summary of Changes

The export checks that each stored record starts as a JSON object with a field before splicing submittedAt and status in front. Any other record fails the page with a 500, which the hourly check counts, rather than sending broken JSON.
