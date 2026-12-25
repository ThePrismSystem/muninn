---
# muninn-lop0
title: Guard the export's JSON splice
status: todo
type: task
priority: low
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/export.ts:15-18 splices record.slice(1) after a prefix, assuming a non-empty object. Check the shape before splicing.
