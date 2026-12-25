---
# muninn-xfvl
title: A session refused as lost or missing on the server can't be acted on
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:24:20Z
parent: muninn-jls8
---

scoring/src/intake.ts:33-36 tells the owner to send it again under a new id, which the app can't do; submit/Outbox.kt:85 ignores a not_found status, so it reads Sent forever. Offer send again under a new id, and treat not_found as final.

## Summary of Changes

A status check answered not_found, and a refusal whose issue has the path LOST_FILE_ISSUE_PATH (file, now what the hourly check gives a lost file), leave the session Lost, which is final. Record offers Send again, which puts it back to wait under a new id, beside Discard. OutboxTest covers a status check that fails or is refused, which the outbox now leaves to the next sync.
