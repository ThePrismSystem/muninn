---
# muninn-pa60
title: A refusal whose R2 delete fails leaks its bytes for good
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:54:00Z
parent: muninn-59iu
---

api/src/intake.ts:89-100 marks the row refused, then deletes the file and releases the bytes. If the delete throws, the retry gets 409 and the bytes stay reserved. Make the delete and release idempotent and sweep refused rows whose file still exists.

## Summary of Changes

A refusal frees its session with releaseSessionBytes, which gives the bytes back and zeroes raw_bytes in one batch, so it never frees them twice. A retried refusal of a refused session finishes the delete and release instead of answering 409, and the first page of each hourly check frees up to 20 refused sessions whose file a failed delete left behind.
