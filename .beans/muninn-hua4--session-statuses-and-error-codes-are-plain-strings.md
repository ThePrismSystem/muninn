---
# muninn-hua4
title: Session statuses and error codes are plain strings
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:24:20Z
parent: muninn-jls8
---

submit/Sent.kt:24,32, ApiClient.kt:19,37, StatusText.kt, Sender.kt compare against literals; a new server status polls forever. Use enums with an unknown fallback.

## Summary of Changes

submit/Status.kt holds SessionStatus and ErrorCode enums, each with a fallback for a value this version doesn't know. The outbox keeps the server's status as written, so a later version can read a new one, and compares through the enum. An unknown status stops the checks and reads as sent, with a note to update Muninn.
