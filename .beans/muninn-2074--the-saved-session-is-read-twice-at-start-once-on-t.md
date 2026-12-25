---
# muninn-2074
title: The saved session is read twice at start, once on the main thread
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:39:21Z
parent: muninn-9sx2
---

MainActivity.kt:105 calls sessionStore.load() on the main thread in onCreate while SessionViewModel loads the same file on IO. Act on the session SessionViewModel loads instead.
