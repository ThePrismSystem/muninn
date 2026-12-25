---
# muninn-2074
title: The saved session is read twice at start, once on the main thread
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:55:49Z
parent: muninn-9sx2
---

MainActivity.kt:105 calls sessionStore.load() on the main thread in onCreate while SessionViewModel loads the same file on IO. Act on the session SessionViewModel loads instead.

## Summary of Changes

SessionStore.saved() checks for the file without decoding it, and MainActivity uses it to open Record on a session in progress; SessionViewModel decodes the session once, on IO.
