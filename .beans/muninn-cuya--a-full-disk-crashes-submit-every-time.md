---
# muninn-cuya
title: A full disk crashes Submit every time
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

session/SessionStore.kt:28 and submit/Outbox.kt:67 throw IOException that app/SessionViewModel.kt doesn't catch. Show a status instead.
