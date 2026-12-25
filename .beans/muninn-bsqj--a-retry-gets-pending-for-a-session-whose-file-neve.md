---
# muninn-bsqj
title: A retry gets pending for a session whose file never reached R2
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:55:44Z
parent: muninn-59iu
---

api/src/sessions.ts:80-132. The row is claimed before SESSIONS.put; a cancelled request leaves a pending row with no file, the retry gets 200 pending, and intake later refuses it as lost. On a same-device retry of a pending row, check R2 and store the bytes again when the file is missing.

## Summary of Changes

A same-device retry of a pending session asks R2 for its file, a read within the budget. When the file is missing, the first upload stopped between claiming the id and storing it, so the retry drops the row and stores the session again. A retry whose file is there still answers 200 with the stored status.
