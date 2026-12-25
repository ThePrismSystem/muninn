---
# muninn-hua4
title: Session statuses and error codes are plain strings
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

submit/Sent.kt:24,32, ApiClient.kt:19,37, StatusText.kt, Sender.kt compare against literals; a new server status polls forever. Use enums with an unknown fallback.
