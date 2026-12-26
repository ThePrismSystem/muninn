---
# muninn-l1lb
title: NotInstalled carries the player's name where every other field holds an id
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:41:49Z
parent: muninn-i8nr
---

session/Setup.kt:55-56,123. Pass the id, or name the field for what it holds.

## Summary of Changes

Renamed SetupIssue.NotInstalled's field to playerName, since it holds the name the Record copy shows.
