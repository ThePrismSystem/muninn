---
# muninn-pa60
title: A refusal whose R2 delete fails leaks its bytes for good
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/intake.ts:89-100 marks the row refused, then deletes the file and releases the bytes. If the delete throws, the retry gets 409 and the bytes stay reserved. Make the delete and release idempotent and sweep refused rows whose file still exists.
