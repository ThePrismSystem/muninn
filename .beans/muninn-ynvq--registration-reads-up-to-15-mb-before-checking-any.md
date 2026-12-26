---
# muninn-ynvq
title: Registration reads up to 1.5 MB before checking anything
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:52:29Z
parent: muninn-59iu
---

api/src/devices.ts:65 reads with the default MAX_BODY_BYTES for a body of about 300 bytes. Pass a small limit.

## Summary of Changes

Registration reads at most MAX_REGISTRATION_BYTES (1,024, in shared) before anything else runs, and readBody now takes its limit from every caller.
