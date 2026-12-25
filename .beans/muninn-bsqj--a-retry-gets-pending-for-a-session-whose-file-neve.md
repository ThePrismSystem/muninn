---
# muninn-bsqj
title: A retry gets pending for a session whose file never reached R2
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/sessions.ts:80-132. The row is claimed before SESSIONS.put; a cancelled request leaves a pending row with no file, the retry gets 200 pending, and intake later refuses it as lost. On a same-device retry of a pending row, check R2 and store the bytes again when the file is missing.
