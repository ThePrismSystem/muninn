---
# muninn-c7lr
title: Test the API's untested edges
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:10:45Z
parent: muninn-59iu
---

+11 minute registration signature (http.ts:247), PUT without Muninn-Device or Muninn-Signature (sessions.ts:198,209), Content-Length over the limit (http.ts:173), a non-UTF-8 registration body (http.ts:217), a DER length past the buffer (crypto.ts:63), and a refusal that loses the race with hide (intake.ts:96).

## Summary of Changes

New tests cover a registration signed 11 minutes ahead, a non-UTF-8 registration body, an upload missing its Muninn-Device or Muninn-Signature header, a Content-Length over the limit refused without pulling the body, a DER s whose length runs past the end, and a refusal whose update loses the race with a hide (409, file and bytes kept).
